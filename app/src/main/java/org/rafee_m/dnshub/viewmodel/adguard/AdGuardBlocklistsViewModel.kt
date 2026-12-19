package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistEdits
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.editServerList
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

/** The AdGuard calls the Blocklists pages make, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardBlocklistCalls {
    suspend fun settings(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot>
    suspend fun catalog(account: AccountId): ApiResult<List<AdGuardBlocklist>>
    suspend fun setMaster(account: AccountId, serverId: String, value: Boolean): ApiResult<Unit>

    /** Production: `editServerList` with `AdGuardSettingRegistry.filterLists` (read fresh, edit, send, re-read). */
    suspend fun editList(
        account: AccountId,
        serverId: String,
        edit: (List<AdGuardListEntry>) -> List<AdGuardListEntry>?,
    ): AdGuardListEdit<AdGuardListEntry>
}

/** What is being saved now; only one thing at a time per page. */
sealed interface AdGuardBlocklistWork {
    data object Master : AdGuardBlocklistWork
    data class Entry(val id: String) : AdGuardBlocklistWork
}

/** A one-off snackbar message, cleared by [AdGuardBlocklistsViewModel.consumeNotice]. */
sealed interface AdGuardBlocklistsNotice {
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardBlocklistsNotice

    /** The list changed on the website or another phone before the tap; the page now shows AdGuard's list. */
    data object ChangedElsewhere : AdGuardBlocklistsNotice
}

/**
 * @param masterEnabled the Blocklists switch (`filter_lists_settings.enabled`); `null` when AdGuard didn't send it.
 * @param entries the server's `filter_list` as last read (or as just tapped, until the re-read arrives).
 * @param loaded set once the settings **and** the catalog were read for the server shown.
 */
data class AdGuardBlocklistsUiState(
    val account: Account? = null,
    val masterEnabled: Boolean? = null,
    val entries: List<AdGuardListEntry> = emptyList(),
    val catalog: List<AdGuardBlocklist> = emptyList(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val saving: AdGuardBlocklistWork? = null,
    val notice: AdGuardBlocklistsNotice? = null,
) {
    val serverName: String? get() = account?.takeIf { it.profileId != null }?.profileName
    val added: List<AddedBlocklist> get() = addedBlocklists(catalog, entries)
    val summary: AdGuardBlocklistsSummary get() = blocklistsSummary(added)
}

/**
 * Settings → Blocklists and its Manage page (plan 2026-12-18-adguard-blocklists, Task 4; AdGuard plan §0.12).
 * One instance serves both pages, so a change made on Manage is already on the page when the user goes back.
 *
 * Same rules as the Security page ([AdGuardSettingsPageViewModel]): opening reads only (AG-24); one write at a time;
 * the control moves at once; **the re-read wins** over the write's status; answers for an (account, server) no longer
 * shown are dropped. Lists change only through [AdGuardBlocklistCalls.editList], which edits AdGuard's **fresh** list
 * by id: the page's own copy is used only to show the tap at once, never sent.
 */
class AdGuardBlocklistsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardBlocklistCalls,
    private val writes: AdGuardServerWrites,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardBlocklistsUiState())
    val state: StateFlow<AdGuardBlocklistsUiState> = _state.asStateFlow()

    private data class Key(val account: AccountId, val serverId: String)

    private var loadedFor: Key? = null
    private var loadJob: Job? = null
    private var writeJob: Job? = null

    /** Called when either page appears: loads if nothing is kept for this account and server, else reads quietly. */
    fun open() {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }
        val serverId = account?.profileId
        if (account == null || serverId == null) {
            reset()
            _state.update { it.copy(account = account) }
            return
        }
        val key = Key(account.id, serverId)
        val kept = _state.value
        if (key == loadedFor && kept.error == null && !kept.gone) {
            _state.update { it.copy(account = account) }
            refresh()
            return
        }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account, loading = true, error = null, gone = false) }
        load(key)
    }

    /** Pull-to-refresh; ignored while something loads or saves. */
    fun refresh() {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.loading || shown.refreshing || shown.saving != null) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(key)
    }

    /** The Blocklists switch. */
    fun setMaster(value: Boolean) {
        val key = writableKey() ?: return
        val before = _state.value.masterEnabled ?: return
        if (before == value) return
        loadJob?.cancel()
        _state.update { it.copy(saving = AdGuardBlocklistWork.Master, refreshing = false, masterEnabled = value) }
        writeJob = viewModelScope.launch {
            val (result, reread) = writes.run(key.account, key.serverId) {
                calls.setMaster(key.account, key.serverId, value) to calls.settings(key.account, key.serverId)
            }
            if (loadedFor != key) return@launch
            val fresh = (reread as? ApiResult.Success)?.value?.filterLists
            val applied = fresh?.enabled?.let { it == value } ?: (result is ApiResult.Success)
            _state.update { state ->
                state.copy(
                    saving = null,
                    masterEnabled = fresh?.enabled ?: if (applied) value else before,
                    entries = fresh?.lists ?: state.entries,
                )
            }
            if (!applied) fail(result)
        }
    }

    /** Switches an added list on or off. */
    fun setEnabled(id: String, enabled: Boolean) = change(id, AdGuardBlocklistEdits.setEnabled(id, enabled))

    /** Adds a catalog list, switched on (Manage). */
    fun add(id: String) = change(id, AdGuardBlocklistEdits.add(id))

    /** Removes a list from the server (Manage). */
    fun remove(id: String) = change(id, AdGuardBlocklistEdits.remove(id))

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    private fun change(id: String, edit: (List<AdGuardListEntry>) -> List<AdGuardListEntry>?) {
        val key = writableKey() ?: return
        val before = _state.value.entries
        // Only to show the tap at once; what is sent is the same edit applied to AdGuard's fresh list.
        val shown = edit(before) ?: return
        if (shown == before) return
        loadJob?.cancel()
        _state.update { it.copy(saving = AdGuardBlocklistWork.Entry(id), refreshing = false, entries = shown) }
        writeJob = viewModelScope.launch {
            val outcome = calls.editList(key.account, key.serverId, edit)
            if (loadedFor != key) return@launch
            when (outcome) {
                is AdGuardListEdit.Written -> {
                    val fresh = (outcome.reread as? ApiResult.Success)?.value?.filterLists
                    _state.update { state ->
                        state.copy(
                            saving = null,
                            entries = fresh?.lists ?: if (outcome.applied) shown else before,
                            masterEnabled = fresh?.enabled ?: state.masterEnabled,
                        )
                    }
                    if (!outcome.applied) fail(outcome.write)
                }
                is AdGuardListEdit.ReadFailed -> {
                    _state.update { it.copy(saving = null, entries = before) }
                    fail(outcome.result)
                }
                AdGuardListEdit.ListUnknown -> _state.update {
                    it.copy(
                        saving = null,
                        entries = before,
                        notice = AdGuardBlocklistsNotice.Failed(AdGuardSettingWriteError.Unknown),
                    )
                }
                is AdGuardListEdit.Refused -> _state.update {
                    it.copy(saving = null, entries = outcome.list, notice = AdGuardBlocklistsNotice.ChangedElsewhere)
                }
                is AdGuardListEdit.Unchanged -> _state.update { it.copy(saving = null, entries = outcome.list) }
            }
        }
    }

    /** The (account, server) a tap may write to now, or `null` while loading, saving or not loaded. */
    private fun writableKey(): Key? {
        val shown = _state.value
        if (shown.saving != null || shown.loading || !shown.loaded) return null
        return loadedFor
    }

    private fun load(key: Key) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val (settings, catalog) = coroutineScope {
                val settings = async { calls.settings(key.account, key.serverId) }
                val catalog = async { calls.catalog(key.account) }
                settings.await() to catalog.await()
            }
            if (loadedFor != key) return@launch
            val gone = settings.adGuardProblem() == AdGuardProblem.NotFound
            val section = (settings as? ApiResult.Success)?.value?.filterLists
            val lists = section?.lists
            val names = (catalog as? ApiResult.Success)?.value
            val error = when {
                gone -> null
                else -> settings.settingsLoadError()
                    ?: catalog.settingsLoadError()
                    // Read fine but without the list: never shown as "nothing added" (AdGuard plan §0.10 H3).
                    ?: AdGuardLoadError.Unknown.takeIf { lists == null || names == null }
            }
            _state.update { state ->
                if (lists != null && names != null) {
                    state.copy(
                        loading = false,
                        refreshing = false,
                        masterEnabled = section?.enabled,
                        entries = lists,
                        catalog = names,
                        loaded = true,
                        gone = false,
                        error = null,
                    )
                } else {
                    state.copy(
                        loading = false,
                        refreshing = false,
                        loaded = state.loaded && !gone,
                        gone = gone,
                        entries = if (gone) emptyList() else state.entries,
                        error = error,
                    )
                }
            }
        }
    }

    private fun reset() {
        loadJob?.cancel()
        writeJob?.cancel()
        loadedFor = null
        _state.update { AdGuardBlocklistsUiState() }
    }

    private fun fail(result: ApiResult<*>) {
        // The token authenticator already signed the account out (CLAUDE.md §11): the page offers "Sign in".
        if (result.adGuardProblem() == AdGuardProblem.Expired) {
            return _state.update { it.copy(error = AdGuardLoadError.SignedOut) }
        }
        _state.update { it.copy(notice = AdGuardBlocklistsNotice.Failed(result.settingsWriteError())) }
    }

    companion object {
        /** Both Blocklists pages use this with the same `viewModel(key = …)`, so they share one instance. */
        const val KEY = "adguard-blocklists"

        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardBlocklistsViewModel needs the Application"
                }
                AdGuardBlocklistsViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = object : AdGuardBlocklistCalls {
                        override suspend fun settings(account: AccountId, serverId: String) =
                            ApiClient.adGuardApiFor(account).serverSettings(serverId)

                        override suspend fun catalog(account: AccountId) =
                            ApiClient.adGuardApiFor(account).blocklistCatalog()

                        override suspend fun setMaster(account: AccountId, serverId: String, value: Boolean) =
                            ApiClient.adGuardApiFor(account)
                                .setServerSetting(serverId, AdGuardSettingRegistry.filterListsEnabled, value)

                        override suspend fun editList(
                            account: AccountId,
                            serverId: String,
                            edit: (List<AdGuardListEntry>) -> List<AdGuardListEntry>?,
                        ) = ApiClient.adGuardApiFor(account).editServerList(
                            writes = ApiClient.adGuardServerWrites,
                            account = account,
                            serverId = serverId,
                            list = AdGuardSettingRegistry.filterLists,
                            edit = edit,
                        )
                    },
                    writes = ApiClient.adGuardServerWrites,
                )
            }
        }
    }
}
