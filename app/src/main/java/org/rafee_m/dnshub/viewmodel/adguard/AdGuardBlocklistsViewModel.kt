package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.userRulesUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistEdits
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.addList
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.changeList
import org.rafee_m.dnshub.data.adguard.settings.editServerList
import org.rafee_m.dnshub.data.adguard.settings.previewList
import org.rafee_m.dnshub.data.adguard.settings.removeList
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.adguard.settings.updateLists
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.exceptionOffer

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

    /** The same for the user rules, where the exception for AdGuard's own address goes. */
    suspend fun editRules(account: AccountId, serverId: String, edit: (List<String>) -> List<String>?): AdGuardListEdit<String>

    /** What the server refuses, for the question before an own list goes on. */
    suspend fun gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?>
}

private fun checking(catalog: List<AdGuardBlocklist>?) = catalog.orEmpty().any { it.customState == AdGuardCustomListState.Checking }

/** The question before an own list, or the page with one on it, is switched on: nobody can see what is in it. */
data class AdGuardOwnListQuestion(val work: AdGuardBlocklistWork, val offer: AdGuardExceptionOffer)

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
 * @param usage the account's rule limit, which own lists share with the user rules; `null` while it isn't known.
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
    val asking: AdGuardOwnListQuestion? = null,
    val usage: AdGuardUsage? = null,
) {
    val serverName: String? get() = account?.takeIf { it.profileId != null }?.profileName
    val added: List<AddedBlocklist> get() = addedBlocklists(catalog, entries)

    /** The account's own lists, on or off on this server. */
    val custom: List<AddedBlocklist> get() = customBlocklists(catalog, entries)
    val summary: AdGuardBlocklistsSummary get() = blocklistsSummary(added + custom)

    /** AdGuard is still reading a list that was just added. */
    val checking: Boolean get() = checking(catalog)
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
    private val calls: AdGuardBlocklistCalls,
    ownCalls: AdGuardCustomListCalls,
    usageCalls: AdGuardRulesUsageCalls,
    private val writes: AdGuardServerWrites,
    private val apiHost: String = ADGUARD_API_HOST,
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

    /** "Rules: 5 of 100": own lists and user rules share that limit. */
    private val counter = AdGuardRulesCounter(viewModelScope, accounts, usageCalls)

    /** Adding and changing the account's own lists. */
    val own = AdGuardCustomLists(
        scope = viewModelScope,
        calls = ownCalls,
        shown = { page.state.value.account?.takeIf { it.hasAdGuardWebApi }?.id },
        lists = { page.catalog.value.orEmpty().filter { it.custom } },
        reread = {
            page.rereadCatalog()
            counter.load()
        },
        refresh = page::refresh,
    )

    /** The list entry being saved, for the row's progress; the page itself only knows "the blocklists list". */
    private val savingEntry = MutableStateFlow<String?>(null)

    /**
     * @param looking what is about to go on, while the server's rules are read or the exception is written; shown as if it were on already.
     * @param listGone AdGuard accepted a list that isn't there any more: it says 200 and stores nothing [live 2026-12-27].
     */
    private data class Talk(
        val looking: AdGuardBlocklistWork? = null,
        val asking: AdGuardOwnListQuestion? = null,
        val listGone: Boolean = false,
    )

    private val talk = MutableStateFlow(Talk())
    private var lookJob: Job? = null
    private var shownServer: Pair<AccountId?, String?>? = null

    val state: StateFlow<AdGuardBlocklistsUiState> = combine(page.state, page.catalog, savingEntry, talk, counter.last) { page, catalog, entry, talk, usage ->
        val stored = page.shownList(listRow)
        val entries = (talk.looking as? AdGuardBlocklistWork.Entry)?.let { stored?.let(AdGuardBlocklistEdits.setCustomEnabled(it.id, true)) } ?: stored
        AdGuardBlocklistsUiState(
            account = page.account,
            masterEnabled = if (talk.looking == AdGuardBlocklistWork.Master) true else page.values[masterRow.id],
            entries = entries.orEmpty(),
            catalog = catalog.orEmpty(),
            loaded = page.loaded && entries != null && catalog != null,
            loading = page.loading,
            refreshing = page.refreshing,
            // Read fine but without the list: never shown as "nothing added" (AdGuard plan §0.10 H3).
            error = page.error ?: AdGuardLoadError.Unknown.takeIf { page.loaded && entries == null },
            gone = page.gone,
            saving = talk.looking ?: when (page.saving) {
                masterRow.id -> AdGuardBlocklistWork.Master
                listRow.id -> entry?.let(AdGuardBlocklistWork::Entry)
                else -> null
            },
            asking = talk.asking,
            usage = usage?.of(page.account?.id)?.rules,
            notice = when (val notice = page.notice) {
                null -> null
                is AdGuardSettingsNotice.Failed ->
                    if (talk.listGone || notice.error == AdGuardSettingWriteError.ChangedElsewhere) {
                        AdGuardBlocklistsNotice.ChangedElsewhere
                    } else {
                        AdGuardBlocklistsNotice.Failed(notice.error)
                    }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardBlocklistsUiState())

    /** Called when either page appears: loads if nothing is kept for this account and server, else reads quietly. */
    fun open() {
        page.open()
        val server = page.state.value.account.let { it?.id to it?.profileId }
        if (shownServer != null && shownServer != server) {
            lookJob?.cancel()
            talk.value = Talk()
            own.closeAll()
        }
        shownServer = server
        counter.load()
    }

    /** Pull-to-refresh; ignored while something loads or saves. */
    fun refresh() {
        page.refresh()
        counter.load()
    }

    /**
     * Follows lists that AdGuard is still reading, until none is left or it takes too long; a pull on the page asks again. The screen runs it
     * while it is shown, so it ends with it.
     */
    suspend fun followNewLists() {
        for (wait in listOf(1_500L, 1_500L, 3_000L, 5_000L, 10_000L)) {
            delay(wait)
            page.rereadCatalog()
            if (!checking(page.catalog.value)) break
        }
        counter.load()
    }

    /** The Blocklists switch. */
    fun setMaster(value: Boolean) = if (value) lookFirst(AdGuardBlocklistWork.Master) else page.set(masterRow, false)

    /** Switches an added list on or off. */
    fun setEnabled(id: String, enabled: Boolean) = change(id, AdGuardBlocklistEdits.setEnabled(id, enabled))

    /** Switches one of the account's own lists on or off for this server. While the page is off a list sleeps, and the page's switch asks. */
    fun setCustomEnabled(id: String, enabled: Boolean) =
        if (enabled && page.state.value.values[masterRow.id] != false) lookFirst(AdGuardBlocklistWork.Entry(id)) else sendCustom(id, enabled)

    /**
     * Reads what the server refuses at this moment, and asks when an own list goes on that nothing keeps from blocking AdGuard's own address: the
     * app couldn't switch it off again (plan 2026-12-27-adguard-custom-blocklists, Task 2).
     */
    private fun lookFirst(work: AdGuardBlocklistWork) {
        val shown = page.state.value
        val account = shown.account ?: return
        val serverId = account.profileId ?: return
        if (!shown.loaded || shown.saving != null || shown.loading || talk.value.looking != null) return
        talk.value = Talk(looking = work)
        lookJob = viewModelScope.launch {
            // Under the lock: a rule may be being saved on a page just left.
            val read = writes.run(account.id, serverId) { calls.gate(account.id, serverId) }
            val gate = (read as? ApiResult.Success)?.value
            // The page's switch wakes own lists only if there are any; a read that failed doesn't say, what is on screen does.
            val ownList = work is AdGuardBlocklistWork.Entry || (gate?.customListOn ?: state.value.custom.any { it.enabled })
            val offer = if (ownList && !read.wasNeverSent()) exceptionOffer(gate, apiHost) else null
            talk.value = Talk(asking = offer?.let { AdGuardOwnListQuestion(work, it) })
            if (offer == null) send(work)
        }
    }

    /** @param withException add the rule that keeps AdGuard's address open first, and switch on only once it is there. */
    fun confirm(withException: Boolean) {
        val work = talk.value.asking?.work ?: return
        // The page couldn't take the change now: the question stays, instead of going without a word.
        if (page.state.value.let { it.loading || it.saving != null }) return
        if (!withException) {
            dismiss()
            return send(work)
        }
        talk.value = Talk(looking = work)
        page.keepAdGuardOpen(
            apiHost,
            then = {
                talk.value = Talk()
                send(work)
            },
            otherwise = { talk.value = Talk() },
        )
    }

    fun dismiss() = talk.update { it.copy(asking = null) }

    private fun send(work: AdGuardBlocklistWork) = when (work) {
        AdGuardBlocklistWork.Master -> page.set(masterRow, true)
        is AdGuardBlocklistWork.Entry -> sendCustom(work.id, true)
    }

    private fun sendCustom(id: String, enabled: Boolean) = change(id, AdGuardBlocklistEdits.setCustomEnabled(id, enabled)) { outcome ->
        if (outcome is AdGuardListEdit.Written && !outcome.applied && outcome.write is ApiResult.Success) {
            talk.update { it.copy(listGone = true) }
            // Its row goes too, with the next catalog.
            page.refresh()
        }
    }

    /** Adds a catalog list, switched on (Manage). */
    fun add(id: String) = change(id, AdGuardBlocklistEdits.add(id))

    /** Removes a list from the server (Manage). */
    fun remove(id: String) = change(id, AdGuardBlocklistEdits.remove(id))

    fun consumeNotice() {
        talk.update { it.copy(listGone = false) }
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

                        override suspend fun editRules(account: AccountId, serverId: String, edit: (List<String>) -> List<String>?) =
                            ApiClient.adGuardApiFor(account)
                                .editServerList(ApiClient.adGuardServerWrites, account, serverId, AdGuardSettingRegistry.userRules, edit)

                        // Without the categories: a list is judged by what keeps AdGuard open, not by what else blocks it.
                        override suspend fun gate(account: AccountId, serverId: String) = productionGate(account, serverId, website = false)
                    },
                    ownCalls = object : AdGuardCustomListCalls {
                        override suspend fun preview(account: AccountId, source: AdGuardListSource) =
                            ApiClient.adGuardWebApiFor(account).previewList(source)

                        override suspend fun add(account: AccountId, name: String, description: String, source: AdGuardListSource) =
                            ApiClient.adGuardWebApiFor(account).addList(name, description, source)

                        override suspend fun change(account: AccountId, id: String, name: String?, description: String?) =
                            ApiClient.adGuardWebApiFor(account).changeList(id, name, description)

                        override suspend fun remove(account: AccountId, id: String) = ApiClient.adGuardWebApiFor(account).removeList(id)

                        override suspend fun update(account: AccountId) = ApiClient.adGuardWebApiFor(account).updateLists()
                    },
                    usageCalls = object : AdGuardRulesUsageCalls {
                        override suspend fun usage(account: AccountId) = ApiClient.adGuardApiFor(account).userRulesUsage()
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
            if (list === AdGuardSettingRegistry.userRules) {
                // Safe for the same reason as below: `userRules` is an AdGuardListSetting<String>.
                @Suppress("UNCHECKED_CAST")
                return calls.editRules(account, serverId, edit as (List<String>) -> List<String>?) as AdGuardListEdit<E>
            }
            check(list === AdGuardSettingRegistry.filterLists) { "Blocklists edits only the blocklists list, and the rule beside it" }
            // Safe: `filterLists` is an AdGuardListSetting<AdGuardListEntry>, so E is AdGuardListEntry here.
            @Suppress("UNCHECKED_CAST")
            return calls.editList(account, serverId, edit as (List<AdGuardListEntry>) -> List<AdGuardListEntry>?)
                as AdGuardListEdit<E>
        }
    }
}
