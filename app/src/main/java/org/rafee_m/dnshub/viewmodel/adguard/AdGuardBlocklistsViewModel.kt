package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistEdits
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.editServerList
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId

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

    /** The account's own lists, on or off on this server. */
    val custom: List<AddedBlocklist> get() = customBlocklists(catalog, entries)
    val summary: AdGuardBlocklistsSummary get() = blocklistsSummary(added + custom)
}

/**
 * Settings → Blocklists and its Manage page (plan 2026-12-18-adguard-blocklists, Task 4; AdGuard plan §0.12).
 * One instance serves both pages, so a change made on Manage is already on the page when the user goes back.
 *
 * Since Slice 8.7 Task 1 (AdGuard plan §0.13 K8) the page logic is the shared [AdGuardServerSettingsPage], with the
 * blocklist catalog as its second read: opening reads only (AG-24); one write at a time; the control moves at once;
 * **the re-read wins** over the write's status; answers for an (account, server) no longer shown are dropped. Lists
 * change only through its `editList`, which edits AdGuard's **fresh** list by id. This class only says which change
 * to make and turns the page's state into this page's [AdGuardBlocklistsUiState].
 *
 * [state] is derived with `combine` + `stateIn` (https://kotlinlang.org/docs/flow.html#composing-multiple-flows), so
 * it updates one dispatch after the page's state, as on the User rules page.
 */
class AdGuardBlocklistsViewModel(
    accounts: AccountRepository,
    calls: AdGuardBlocklistCalls,
    writes: AdGuardServerWrites,
) : ViewModel() {

    private val masterRow = AdGuardSettingRegistry.filterListsEnabled
    private val listRow = AdGuardSettingRegistry.filterLists

    private val page = AdGuardServerSettingsPage(
        scope = viewModelScope,
        rows = listOf(masterRow),
        accounts = accounts,
        calls = calls.asSettingsCalls(),
        writes = writes,
        catalogRead = calls::catalog,
    )

    /** The list entry being saved, for the row's progress; the page itself only knows "the blocklists list". */
    private val savingEntry = MutableStateFlow<String?>(null)

    /** AdGuard accepted a list that isn't there any more: it says 200 and stores nothing [live 2026-12-27]. */
    private val listGone = MutableStateFlow(false)

    val state: StateFlow<AdGuardBlocklistsUiState> = combine(page.state, page.catalog, savingEntry, listGone) { page, catalog, entry, gone ->
        val entries = page.shownList(listRow)
        AdGuardBlocklistsUiState(
            account = page.account,
            masterEnabled = page.values[masterRow.id],
            entries = entries.orEmpty(),
            catalog = catalog.orEmpty(),
            loaded = page.loaded && entries != null && catalog != null,
            loading = page.loading,
            refreshing = page.refreshing,
            // Read fine but without the list: never shown as "nothing added" (AdGuard plan §0.10 H3).
            error = page.error ?: AdGuardLoadError.Unknown.takeIf { page.loaded && entries == null },
            gone = page.gone,
            saving = when (page.saving) {
                masterRow.id -> AdGuardBlocklistWork.Master
                listRow.id -> entry?.let(AdGuardBlocklistWork::Entry)
                else -> null
            },
            notice = when (val notice = page.notice) {
                null -> null
                is AdGuardSettingsNotice.Failed ->
                    if (gone || notice.error == AdGuardSettingWriteError.ChangedElsewhere) {
                        AdGuardBlocklistsNotice.ChangedElsewhere
                    } else {
                        AdGuardBlocklistsNotice.Failed(notice.error)
                    }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardBlocklistsUiState())

    /** Called when either page appears: loads if nothing is kept for this account and server, else reads quietly. */
    fun open() = page.open()

    /** Pull-to-refresh; ignored while something loads or saves. */
    fun refresh() = page.refresh()

    /** The Blocklists switch. */
    fun setMaster(value: Boolean) = page.set(masterRow, value)

    /** Switches an added list on or off. */
    fun setEnabled(id: String, enabled: Boolean) = change(id, AdGuardBlocklistEdits.setEnabled(id, enabled))

    /** Switches one of the account's own lists on or off for this server. */
    fun setCustomEnabled(id: String, enabled: Boolean) = change(id, AdGuardBlocklistEdits.setCustomEnabled(id, enabled)) { outcome ->
        if (outcome is AdGuardListEdit.Written && !outcome.applied && outcome.write is ApiResult.Success) {
            listGone.value = true
            // Its row goes too, with the next catalog.
            page.refresh()
        }
    }

    /** Adds a catalog list, switched on (Manage). */
    fun add(id: String) = change(id, AdGuardBlocklistEdits.add(id))

    /** Removes a list from the server (Manage). */
    fun remove(id: String) = change(id, AdGuardBlocklistEdits.remove(id))

    fun consumeNotice() {
        listGone.value = false
        page.consumeNotice()
    }

    private fun change(
        id: String,
        edit: (List<AdGuardListEntry>) -> List<AdGuardListEntry>?,
        onDone: (AdGuardListEdit<AdGuardListEntry>) -> Unit = {},
    ) {
        // Nothing to send when the edit wouldn't change what is shown (e.g. adding a list already added).
        val shown = page.state.value.shownList(listRow) ?: return
        if (edit(shown).let { it == null || it == shown }) return
        val started = page.editList(listRow, edit, onDone = { done ->
            savingEntry.value = null
            onDone(done.outcome)
        })
        if (started) savingEntry.value = id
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

/**
 * The Blocklists calls as the shared page's calls. The page asks only for the Blocklists switch and the blocklists
 * list (its rows and edits come from this file), so any other setting is a programming error.
 */
private fun AdGuardBlocklistCalls.asSettingsCalls(): AdGuardServerSettingsCalls {
    val calls = this
    return object : AdGuardServerSettingsCalls {
        override suspend fun read(account: AccountId, serverId: String) = calls.settings(account, serverId)

        override suspend fun write(
            account: AccountId,
            serverId: String,
            setting: AdGuardBooleanSetting,
            value: Boolean,
        ): ApiResult<Unit> {
            check(setting === AdGuardSettingRegistry.filterListsEnabled) { "Blocklists writes only its switch" }
            return calls.setMaster(account, serverId, value)
        }

        override suspend fun <V : Any> writeValue(
            account: AccountId,
            serverId: String,
            setting: AdGuardValueSetting<V>,
            value: V,
        ): ApiResult<Unit> = error("Blocklists has only its switch and its list")

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> {
            check(list === AdGuardSettingRegistry.filterLists) { "Blocklists edits only the blocklists list" }
            // Safe: `filterLists` is an AdGuardListSetting<AdGuardListEntry>, so E is AdGuardListEntry here.
            @Suppress("UNCHECKED_CAST")
            return calls.editList(account, serverId, edit as (List<AdGuardListEntry>) -> List<AdGuardListEntry>?)
                as AdGuardListEdit<E>
        }
    }
}
