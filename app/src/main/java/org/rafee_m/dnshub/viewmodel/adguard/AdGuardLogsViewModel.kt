package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogOrigin
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogPage
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.plusLogEntries
import org.rafee_m.dnshub.domain.adguard.query
import org.rafee_m.dnshub.domain.adguard.regrouped
import org.rafee_m.dnshub.domain.adguard.withNewerLogEntries

/**
 * The Logs tab of an AdGuard account: the query log, newest first, read only (screens design §7.13; plans
 * 2026-12-23-adguard-logs and 2026-12-23-adguard-log-filters).
 *
 * **Where the log comes from (D23):** the website's own call for a password sign-in, the official one for an API key and
 * when the first fails ([webFallback]). A list never mixes them, because their page cursors differ. A filter only the
 * website's log knows never falls back: the official one would ignore it and show every request (F7).
 *
 * **Filters:** the search and the status act on the list at once; everything in the Filters sheet changes a **draft**, which is
 * applied when the sheet closes: one request, not one per tap (F4). The draft lives here, so it survives a rotation.
 *
 * **Battery and speed:** nothing loads until the tab opens ([open]). Names and the filters' choices are asked only when they
 * are needed. New requests are looked for only while [keepFresh] runs: the screen runs it while it is visible, and auto refresh
 * is off until the user turns it on (F2). Folding runs on [foldDispatcher], off the main thread.
 *
 * **Several accounts:** another account or server drops the rows at once and cancels what is running, so nothing of the
 * previous one can appear under the next (structured concurrency: a cancelled coroutine never reaches its next line).
 * https://kotlinlang.org/docs/cancellation-and-timeouts.html
 *
 * @param clock the time in milliseconds, injected so tests control it (CLAUDE.md §9).
 */
class AdGuardLogsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardLogCalls,
    private val foldDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private data class Key(val account: AccountId, val serverId: String)

    /**
     * The list on screen: what was asked, and where its older and newer requests are. A new one is made for every first page, so
     * an answer that belongs to a replaced list is recognised by identity (`===`) and dropped.
     */
    private class OpenList(
        val query: AdGuardLogQuery,
        val origin: AdGuardLogOrigin,
        var next: String?,
        var newer: String?,
    )

    private enum class NameKind { Devices, Servers, Blocklists, Services }

    private val _state = MutableStateFlow(AdGuardLogsUiState())
    val state: StateFlow<AdGuardLogsUiState> = _state.asStateFlow()

    private var loadedFor: Key? = null
    private var list: OpenList? = null
    private var pageJob: Job? = null
    private var searchJob: Job? = null
    private var keepingJob: Job? = null
    private var websiteLogBroken = false
    private val askedNames = mutableSetOf<NameKind>()

    /** Everything else that asks AdGuard for this account and server; cancelled together by [reset]. */
    private val sideJobs = mutableListOf<Job>()

    /** Rows are changed by older pages, new requests and the group switch; one at a time, or one would undo another. */
    private val rowsLock = Mutex()

    init {
        viewModelScope.launch {
            accounts.active.collect { account ->
                val key = account.key()
                if (loadedFor != null && key != loadedFor) reset()
                // Always the account in use, so the screen can open again when it changes under an open tab.
                _state.update {
                    it.copy(
                        account = account.takeIf { key != null },
                        websiteLog = key != null && account?.hasAdGuardWebApi == true && !websiteLogBroken,
                    )
                }
            }
        }
    }

    /**
     * Called when the tab appears: loads, or shows the kept rows and reads the newest page again.
     *
     * @param restored Android only recreated the screen (rotation): the list keeps its place, so kept rows stay as they are.
     */
    fun open(restored: Boolean = false) {
        val account = accounts.active.value
        val key = account.key()
        if (key == null) {
            reset()
            return
        }
        val kept = key == loadedFor && _state.value.loaded
        if (key == loadedFor && !kept && _state.value.loading) return
        if (key != loadedFor && loadedFor != null) reset()
        loadedFor = key
        _state.update { it.copy(account = account, websiteLog = account?.hasAdGuardWebApi == true && !websiteLogBroken) }
        when {
            !kept -> loadFirst(key, refreshing = false)
            !restored -> refresh()
        }
    }

    /**
     * Shows exactly these requests: a number tapped in the Stats tab. Reads at once, so the list is on its way when the tab appears;
     * its [open] then finds it loading and doesn't ask again.
     */
    fun show(filter: AdGuardLogFilter) {
        val account = accounts.active.value
        val key = account.key() ?: return
        // First forget another account's or server's list: `reset` would also forget the new filter.
        if (loadedFor != null && key != loadedFor) reset()
        loadedFor = key
        _state.update {
            it.copy(
                account = account,
                websiteLog = account?.hasAdGuardWebApi == true && !websiteLogBroken,
                filter = filter,
                draft = null,
            )
        }
        startOver()
        // What is kept may have been changed in Settings since, and [open] asks nothing while this loads.
        loadedFor?.let(::askKeeping)
    }

    /** Pull-to-refresh, and "Retry" after a failed first page: the newest page again; the rows stay until it is there. */
    fun refresh() {
        val key = loadedFor ?: return
        if (_state.value.loading || _state.value.refreshing) return
        loadFirst(key, refreshing = _state.value.loaded)
    }

    // --- filters ---

    fun setStatus(status: AdGuardLogResult?) = apply(_state.value.filter.copy(status = status))

    /** Typing: the text shows at once, the log is asked when the user pauses. */
    fun setSearch(text: String) {
        if (text == _state.value.filter.search) return
        _state.update { it.copy(filter = it.filter.copy(search = text)) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DELAY_MILLIS)
            startOver()
        }
    }

    /** The keyboard's search key: no need to wait. */
    fun searchNow() {
        if (searchJob?.isActive == true) startOver()
    }

    /** Opens the Filters sheet. Its choices are read again each time: devices and servers change in this app. */
    fun openFilters() = _state.update { it.copy(draft = it.filter, choices = emptyMap()) }

    /** Changes the open sheet's draft; other servers have other devices, countries and companies. */
    fun changeDraft(draft: AdGuardLogFilter) = _state.update { state ->
        when {
            state.draft == null -> state
            state.draft.servers == draft.servers -> state.copy(draft = draft)
            else -> state.copy(draft = draft, choices = state.choices.filterKeys { it == AdGuardLogChoiceKind.Servers })
        }
    }

    /** Closes the sheet and uses what was chosen. */
    fun closeFilters() {
        val draft = _state.value.draft ?: return
        _state.update { it.copy(draft = null) }
        apply(draft.copy(status = _state.value.filter.status, search = _state.value.filter.search))
    }

    /** A chip's ✕, "Reset filters". */
    fun setFilter(filter: AdGuardLogFilter) = apply(filter)

    private fun apply(filter: AdGuardLogFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter) }
        startOver()
    }

    /** Another question: the old rows would be wrong under it, so they go at once. */
    private fun startOver() {
        searchJob?.cancel()
        list = null
        _state.update { it.copy(rows = emptyList(), pages = 0, loaded = false, unseen = false) }
        loadedFor?.let { loadFirst(it, refreshing = false) }
    }

    /** Reads what one page of the sheet offers, unless it is there already or on its way. */
    fun loadChoices(kind: AdGuardLogChoiceKind) {
        val key = loadedFor ?: return
        val draft = _state.value.draft ?: return
        when (_state.value.choices[kind]) {
            AdGuardLogChoices.Loading, is AdGuardLogChoices.Ready -> return
            AdGuardLogChoices.Failed, null -> Unit
        }
        val servers = draft.query(key.serverId, clock()).serverIds
        _state.update { it.copy(choices = it.choices + (kind to AdGuardLogChoices.Loading)) }
        sideJobs += viewModelScope.launch {
            val result = when (kind) {
                AdGuardLogChoiceKind.Servers -> calls.servers(key.account).toChoices { AdGuardLogChoice(it.id, it.name) }
                AdGuardLogChoiceKind.Devices -> calls.devices(key.account, servers).toChoices { AdGuardLogChoice(it.id, it.name) }
                AdGuardLogChoiceKind.Countries -> calls.countries(key.account, servers).toChoices { it }
                AdGuardLogChoiceKind.Contents -> calls.contents(key.account, servers).toChoices { it }
                AdGuardLogChoiceKind.Companies -> calls.companies(key.account, servers).toChoices { it }
            }
            _state.update { state ->
                // The sheet was closed, or other servers were chosen, while this was on its way.
                val current = state.draft?.servers == draft.servers && state.choices[kind] == AdGuardLogChoices.Loading
                if (current) state.copy(choices = state.choices + (kind to result)) else state
            }
        }
    }

    /** "Group requests": the same requests, shown differently, so nothing is asked. */
    fun setGrouped(grouped: Boolean) {
        if (grouped == _state.value.grouped) return
        _state.update { it.copy(grouped = grouped) }
        viewModelScope.launch {
            rowsLock.withLock {
                val before = _state.value.rows
                val rows = withContext(foldDispatcher) { before.regrouped(_state.value.grouped) }
                // Another filter or account may have emptied the list meanwhile.
                _state.update { if (it.rows === before) it.copy(rows = rows) else it }
            }
        }
    }

    // --- new requests ---

    fun setAutoRefresh(interval: AdGuardLogAutoRefresh?) = _state.update { it.copy(autoRefresh = interval) }

    /** The user is at the top of the list, where the new requests are. */
    fun consumeUnseen() = _state.update { it.copy(unseen = false) }

    /**
     * Looks for new requests in the chosen interval, for as long as it runs. It never returns: the screen calls it while it is
     * visible (`repeatOnLifecycle`) and cancels it otherwise, so nothing is asked in the background.
     */
    suspend fun keepFresh() {
        state.map { it.runningAutoRefresh }.distinctUntilChanged().collectLatest { interval ->
            // collectLatest cancels this loop as soon as the interval changes or auto refresh stops.
            while (interval != null) {
                delay(interval.millis)
                readNewer()
            }
        }
    }

    private suspend fun readNewer() {
        val key = loadedFor ?: return
        val open = list ?: return
        val state = _state.value
        if (state.loading || state.refreshing) return
        val readAt = state.readAtMillis ?: return
        // AdGuard gives new requests only for a recent cursor, and says nothing when it is too old (docs/API.md §3.3).
        if (clock() - readAt > NEWER_MAX_AGE_MILLIS) return refresh()
        var cursor = open.newer ?: return
        var found = emptyList<AdGuardLogEntry>()
        var hasMore = true
        var asked = 0
        while (hasMore) {
            // So many new requests that reading the newest page is less work.
            if (asked++ == MAX_PAGES_AT_ONCE) return refresh()
            val result = calls.newer(key.account, open.query, cursor)
            if (list !== open) return
            if (result !is ApiResult.Success) {
                _state.update { it.copy(error = result.settingsLoadError() ?: AdGuardLoadError.Unknown) }
                return
            }
            // The oldest of the new ones come first, so each further answer goes before what was found.
            found = result.value.entries + found
            cursor = result.value.cursor
            hasMore = result.value.hasMore
        }
        rowsLock.withLock {
            val before = _state.value.rows
            val rows = withContext(foldDispatcher) { before.withNewerLogEntries(found, _state.value.grouped) }
            if (list !== open) return
            open.newer = cursor
            _state.update { it.copy(rows = rows, readAtMillis = clock(), unseen = it.unseen || rows !== before) }
        }
        askNames(key, open.query, found)
    }

    // --- pages ---

    /** The next, older page; ignored while a page loads or when there is none. */
    fun loadMore() {
        val key = loadedFor ?: return
        val open = list ?: return
        val state = _state.value
        if (!state.loaded || state.loading || state.refreshing) return
        if (state.more == AdGuardLogMore.Loading || state.more == AdGuardLogMore.End) return
        _state.update { it.copy(more = AdGuardLogMore.Loading) }
        pageJob = viewModelScope.launch {
            val more = readOlder(key, open)
            _state.update { it.copy(more = more) }
        }
    }

    private fun loadFirst(key: Key, refreshing: Boolean) {
        pageJob?.cancel()
        searchJob?.cancel()
        _state.update { it.copy(loading = !refreshing, refreshing = refreshing, more = AdGuardLogMore.End, error = null) }
        // With a refresh, and as long as nothing is logged: the user may just have changed it.
        if (refreshing || _state.value.keeping?.logsNothing != false) askKeeping(key)
        pageJob = viewModelScope.launch {
            val filter = _state.value.filter
            val query = filter.query(key.serverId, clock())
            val (origin, result) = firstPage(key, query)
            if (result !is ApiResult.Success) {
                _state.update { state ->
                    state.copy(
                        loading = false,
                        refreshing = false,
                        // The kept rows stay usable, and their older pages are still where they were. But only on a
                        // tap: `Idle` would make the list ask by itself right after this failure.
                        more = if (state.loaded && list?.next != null) AdGuardLogMore.Paused else AdGuardLogMore.End,
                        error = result.settingsLoadError() ?: AdGuardLoadError.Unknown,
                    )
                }
                return@launch
            }
            val open = OpenList(query, origin, next = result.value.nextCursor, newer = result.value.newerCursor)
            askedNames.remove(NameKind.Devices)
            append(result.value.entries, replace = true)
            list = open
            _state.update { it.copy(readAtMillis = clock(), canGrow = query.canGrow, unseen = false) }
            askNames(key, query, result.value.entries)
            val more = when {
                open.next == null -> AdGuardLogMore.End
                _state.value.rows.isEmpty() -> readOlder(key, open)
                else -> AdGuardLogMore.Idle
            }
            _state.update { it.copy(loading = false, refreshing = false, loaded = true, more = more) }
        }
    }

    /** The newest page, from the website's log where possible, and which log it came from. */
    private suspend fun firstPage(key: Key, query: AdGuardLogQuery): Pair<AdGuardLogOrigin, ApiResult<AdGuardLogPage>> {
        // Only the website's log can answer some questions. The sheet doesn't offer those once it has failed, but Stats leads to
        // them: then it is worth another try, because the official log refuses.
        if (_state.value.websiteLog || (query.needsWebsite && accounts.active.value?.hasAdGuardWebApi == true)) {
            val result = calls.page(key.account, AdGuardLogOrigin.Website, query, cursor = null)
            if (query.needsWebsite) return AdGuardLogOrigin.Website to result
            when (result.webFallback()) {
                AdGuardWebFallback.None -> return AdGuardLogOrigin.Website to result
                AdGuardWebFallback.Once -> Unit
                AdGuardWebFallback.Always -> {
                    websiteLogBroken = true
                    _state.update { it.copy(websiteLog = false) }
                }
            }
        }
        return AdGuardLogOrigin.Official to calls.page(key.account, AdGuardLogOrigin.Official, query, cursor = null)
    }

    /**
     * Reads older pages until one adds a row, at most [MAX_PAGES_AT_ONCE]: a page can fold completely into the last row,
     * or hold nothing that matches, and the list would otherwise wait for a scroll that never comes (N5).
     */
    private suspend fun readOlder(key: Key, open: OpenList): AdGuardLogMore {
        repeat(MAX_PAGES_AT_ONCE) {
            val cursor = open.next ?: return AdGuardLogMore.End
            val result = calls.page(key.account, open.origin, open.query, cursor)
            if (result !is ApiResult.Success) return AdGuardLogMore.Failed
            val added = append(result.value.entries, replace = false)
            // Only now: were this cancelled (a refresh) before its rows were shown, the page would be lost.
            open.next = result.value.nextCursor
            askNames(key, open.query, result.value.entries)
            if (added) return if (open.next == null) AdGuardLogMore.End else AdGuardLogMore.Idle
        }
        return if (open.next == null) AdGuardLogMore.End else AdGuardLogMore.Paused
    }

    /** Puts [entries] under the rows, or in their place; says whether there are more rows than before. */
    private suspend fun append(entries: List<AdGuardLogEntry>, replace: Boolean): Boolean = rowsLock.withLock {
        val before = if (replace) emptyList() else _state.value.rows
        val rows = withContext(foldDispatcher) { before.plusLogEntries(entries, _state.value.grouped) }
        _state.update { it.copy(rows = rows, pages = if (replace) 1 else it.pages + 1) }
        rows.size > before.size
    }

    /** What AdGuard keeps of this account, beside the log: the rows don't wait for it, and without an answer nothing is said. */
    private fun askKeeping(key: Key) {
        if (accounts.active.value?.hasAdGuardWebApi != true) return
        keepingJob?.cancel()
        keepingJob = viewModelScope.launch {
            val result = calls.keeping(key.account)
            if (result is ApiResult.Success) _state.update { it.copy(keeping = result.value) }
        }
    }

    // --- names ---

    /** Asks for the names the new entries need and nobody asked for yet; a failed read is tried again with a later page. */
    private fun askNames(key: Key, query: AdGuardLogQuery, entries: List<AdGuardLogEntry>) {
        if (entries.any { it.deviceId != null && it.deviceName == null }) {
            askOnce(NameKind.Devices, { calls.devices(key.account, query.serverIds) }) { names, list ->
                names.copy(devices = list.associate { it.id to it.name })
            }
        }
        if (entries.any { it.serverId != null && it.serverName == null && it.serverId != key.serverId }) {
            askOnce(NameKind.Servers, { calls.servers(key.account) }) { names, list ->
                names.copy(servers = list.associate { it.id to it.name })
            }
        }
        if (entries.any { it.source == AdGuardLogSource.Blocklist }) {
            askOnce(NameKind.Blocklists, { calls.blocklists(key.account) }) { names, list ->
                names.copy(
                    blocklists = list.associate { it.id to it.name },
                    blocklistNumbers = list.mapNotNull { l -> l.number?.let { l.id to it } }.toMap(),
                )
            }
        }
        if (entries.any { it.source == AdGuardLogSource.Service }) {
            askOnce(NameKind.Services, { calls.services(key.account) }) { names, list ->
                names.copy(services = list.associate { it.id to it.name })
            }
        }
    }

    private fun <T> askOnce(
        kind: NameKind,
        read: suspend () -> ApiResult<T>,
        store: (AdGuardLogNames, T) -> AdGuardLogNames,
    ) {
        if (!askedNames.add(kind)) return
        sideJobs += viewModelScope.launch {
            when (val result = read()) {
                is ApiResult.Success -> _state.update { it.copy(names = store(it.names, result.value)) }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    askedNames.remove(kind)
            }
        }
    }

    /**
     * Forget everything of the previous account or server. The status, the group switch and the interval stay, they are the
     * user's way of reading; the other filters hold ids the next account doesn't have (F5).
     */
    private fun reset() {
        pageJob?.cancel()
        searchJob?.cancel()
        keepingJob?.cancel()
        sideJobs.forEach(Job::cancel)
        sideJobs.clear()
        askedNames.clear()
        loadedFor = null
        list = null
        websiteLogBroken = false
        _state.update {
            AdGuardLogsUiState(filter = it.filter.forAnotherServer(), grouped = it.grouped, autoRefresh = it.autoRefresh)
        }
    }

    private fun Account?.key(): Key? {
        if (this == null || service != DnsService.ADGUARD || !signedIn) return null
        return profileId?.let { Key(id, it) }
    }

    companion object {
        internal const val MAX_PAGES_AT_ONCE = 5
        internal const val SEARCH_DELAY_MILLIS = 500L

        /** Longer than any interval but well inside the 90 minutes for which AdGuard was seen to know every new request. */
        internal const val NEWER_MAX_AGE_MILLIS = 45 * 60_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardLogsViewModel needs the Application"
                }
                AdGuardLogsViewModel(AccountRepositories.getInstance(application), productionLogCalls())
            }
        }
    }
}
