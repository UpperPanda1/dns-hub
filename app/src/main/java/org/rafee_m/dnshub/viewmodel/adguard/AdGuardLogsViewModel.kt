package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFilter
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogOrigin
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogPage
import org.rafee_m.dnshub.data.adguard.logs.logPage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.webServiceCatalog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.plusLogEntries

/** The AdGuard calls of the Logs tab, for one stored account (production: `ApiClient`). All of them only read. */
interface AdGuardLogCalls {
    suspend fun page(
        account: AccountId,
        serverId: String,
        origin: AdGuardLogOrigin,
        filter: AdGuardLogFilter,
        cursor: String?,
    ): ApiResult<AdGuardLogPage>

    suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>>
    suspend fun blocklists(account: AccountId): ApiResult<List<AdGuardBlocklist>>
    suspend fun services(account: AccountId): ApiResult<List<AdGuardWebService>>
}

/** Names for the ids in the log. A missing one is no error: the row then shows less. */
data class AdGuardLogNames(
    val devices: Map<String, String> = emptyMap(),
    val blocklists: Map<String, String> = emptyMap(),
    val services: Map<String, String> = emptyMap(),
)

/** What the end of the list is doing. */
enum class AdGuardLogMore {
    /** Older pages exist; the list asks for the next one when the user gets near its end. */
    Idle,
    Loading,

    /** The last older page failed: a "Retry" button, never an automatic second try. */
    Failed,

    /** Several pages in a row had nothing to show: a "Load more" button, so the app doesn't read the whole log alone. */
    Paused,
    End,
}

/**
 * @param account the active AdGuard account; its `profileId` is the server whose log is shown.
 * @param pages how many pages were read since the first; the list's "near the end" trigger depends on it, because a page
 *   can arrive without adding a row (its requests folded into the row above).
 * @param loaded a first page arrived for this account, server and filter: until then "nothing logged" isn't known.
 */
data class AdGuardLogsUiState(
    val account: Account? = null,
    val filter: AdGuardLogFilter = AdGuardLogFilter.All,
    val rows: List<AdGuardLogRow> = emptyList(),
    val names: AdGuardLogNames = AdGuardLogNames(),
    val pages: Int = 0,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val more: AdGuardLogMore = AdGuardLogMore.End,
    val error: AdGuardLoadError? = null,
) {
    /** The filter there is nothing for, once that is certain: read to the end, nothing running. Else `null`. */
    val empty: AdGuardLogFilter?
        get() = filter.takeIf { loaded && !loading && !refreshing && rows.isEmpty() && more == AdGuardLogMore.End }
}

/** What a failed **first** page of the website's log means for the official one (plan Task 1b). */
internal enum class AdGuardLogFallback { None, Once, Always }

/**
 * - An answer the app can't use (400, 404, unreadable) means the private call changed: use the official log from now on.
 * - 401: the token authenticator never refreshes for a private path while the token looks valid (CLAUDE.md §11). The
 *   official call does, so it is tried once; the next first page asks the website again.
 * - Anything else (offline, 403, 429, server error) would fail there too, or must not be asked twice.
 */
internal fun ApiResult<*>.logFallback(): AdGuardLogFallback = when (this) {
    is ApiResult.Success, is ApiResult.NetworkFailure -> AdGuardLogFallback.None
    is ApiResult.SerializationFailure -> AdGuardLogFallback.Always
    is ApiResult.ServerFailure -> when (status) {
        400, 404 -> AdGuardLogFallback.Always
        401 -> AdGuardLogFallback.Once
        else -> AdGuardLogFallback.None
    }
}

/**
 * The Logs tab of an AdGuard account: the query log of the server being configured, newest first, read only (screens
 * design §7.13; plan 2026-12-23-adguard-logs, Task 4).
 *
 * **Where the log comes from (D23):** the website's own call for a password sign-in, the official one for an API key and
 * when the first fails ([logFallback]). A list never mixes them, because their page cursors differ.
 *
 * **Battery and speed:** nothing loads until the tab opens ([open]). Coming back shows the kept rows at once and reads the
 * newest page again quietly. Names are asked only when a row needs them: blocklists and services once, devices again with
 * each newest page, because they are renamed and added in this app. No polling. Folding runs on [foldDispatcher], off the
 * main thread.
 *
 * **Several accounts:** another account or server drops the rows at once and cancels what is running, so nothing of the
 * previous one can appear under the next (structured concurrency: a cancelled coroutine never reaches its next line).
 * https://kotlinlang.org/docs/cancellation-and-timeouts.html
 */
class AdGuardLogsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardLogCalls,
    private val foldDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private data class Key(val account: AccountId, val serverId: String)

    /** Where the next, older page is: a cursor belongs to the log that gave it. */
    private data class NextPage(val origin: AdGuardLogOrigin, val cursor: String)

    private enum class NameKind { Devices, Blocklists, Services }

    private val _state = MutableStateFlow(AdGuardLogsUiState())
    val state: StateFlow<AdGuardLogsUiState> = _state.asStateFlow()

    private var loadedFor: Key? = null
    private var next: NextPage? = null
    private var pageJob: Job? = null
    private var websiteLogBroken = false
    private val askedNames = mutableSetOf<NameKind>()
    private val nameJobs = mutableListOf<Job>()

    init {
        viewModelScope.launch {
            accounts.active.collect { account ->
                val key = account.key()
                if (loadedFor != null && key != loadedFor) reset()
                // Always the account in use, so the screen can open again when it changes under an open tab.
                _state.update { it.copy(account = account.takeIf { key != null }) }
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
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account) }
        when {
            !kept -> loadFirst(key, refreshing = false)
            !restored -> refresh()
        }
    }

    /** Pull-to-refresh, and "Retry" after a failed first page: the newest page again; the rows stay until it is there. */
    fun refresh() {
        val key = loadedFor ?: return
        if (_state.value.loading || _state.value.refreshing) return
        loadFirst(key, refreshing = _state.value.loaded)
    }

    fun setFilter(filter: AdGuardLogFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter, rows = emptyList(), pages = 0, loaded = false) }
        loadedFor?.let { loadFirst(it, refreshing = false) }
    }

    /** The next, older page; ignored while a page loads or when there is none. */
    fun loadMore() {
        val key = loadedFor ?: return
        val state = _state.value
        if (!state.loaded || state.loading || state.refreshing) return
        if (state.more == AdGuardLogMore.Loading || state.more == AdGuardLogMore.End) return
        _state.update { it.copy(more = AdGuardLogMore.Loading) }
        pageJob = viewModelScope.launch {
            val more = readOlder(key, state.filter)
            _state.update { it.copy(more = more) }
        }
    }

    private fun loadFirst(key: Key, refreshing: Boolean) {
        pageJob?.cancel()
        _state.update { it.copy(loading = !refreshing, refreshing = refreshing, more = AdGuardLogMore.End, error = null) }
        pageJob = viewModelScope.launch {
            val filter = _state.value.filter
            val (origin, result) = firstPage(key, filter)
            if (result !is ApiResult.Success) {
                _state.update { state ->
                    state.copy(
                        loading = false,
                        refreshing = false,
                        // The kept rows stay usable, and their older pages are still where they were. But only on a
                        // tap: `Idle` would make the list ask by itself right after this failure.
                        more = if (state.loaded && next != null) AdGuardLogMore.Paused else AdGuardLogMore.End,
                        error = result.settingsLoadError() ?: AdGuardLoadError.Unknown,
                    )
                }
                return@launch
            }
            askedNames.remove(NameKind.Devices)
            show(key, emptyList(), result.value.entries, pages = 1)
            next = result.value.nextCursor?.let { NextPage(origin, it) }
            val more = when {
                next == null -> AdGuardLogMore.End
                _state.value.rows.isEmpty() -> readOlder(key, filter)
                else -> AdGuardLogMore.Idle
            }
            _state.update { it.copy(loading = false, refreshing = false, loaded = true, more = more) }
        }
    }

    /** The newest page, from the website's log where possible, and which log it came from. */
    private suspend fun firstPage(key: Key, filter: AdGuardLogFilter): Pair<AdGuardLogOrigin, ApiResult<AdGuardLogPage>> {
        val website = accounts.active.value?.hasAdGuardWebApi == true && !websiteLogBroken
        if (website) {
            val result = calls.page(key.account, key.serverId, AdGuardLogOrigin.Website, filter, cursor = null)
            when (result.logFallback()) {
                AdGuardLogFallback.None -> return AdGuardLogOrigin.Website to result
                AdGuardLogFallback.Once -> Unit
                AdGuardLogFallback.Always -> websiteLogBroken = true
            }
        }
        return AdGuardLogOrigin.Official to
            calls.page(key.account, key.serverId, AdGuardLogOrigin.Official, filter, cursor = null)
    }

    /**
     * Reads older pages until one adds a row, at most [MAX_PAGES_AT_ONCE]: a page can fold completely into the last row,
     * or hold nothing blocked, and the list would otherwise wait for a scroll that never comes (N5).
     */
    private suspend fun readOlder(key: Key, filter: AdGuardLogFilter): AdGuardLogMore {
        repeat(MAX_PAGES_AT_ONCE) {
            val page = next ?: return AdGuardLogMore.End
            val result = calls.page(key.account, key.serverId, page.origin, filter, page.cursor)
            if (result !is ApiResult.Success) return AdGuardLogMore.Failed
            val before = _state.value.rows
            show(key, before, result.value.entries, pages = _state.value.pages + 1)
            // Only now: were this cancelled (a refresh) before its rows were shown, the page would be lost.
            next = result.value.nextCursor?.let { page.copy(cursor = it) }
            if (_state.value.rows.size > before.size) return if (next == null) AdGuardLogMore.End else AdGuardLogMore.Idle
        }
        return if (next == null) AdGuardLogMore.End else AdGuardLogMore.Paused
    }

    private suspend fun show(key: Key, before: List<AdGuardLogRow>, entries: List<AdGuardLogEntry>, pages: Int) {
        val rows = withContext(foldDispatcher) { before.plusLogEntries(entries) }
        _state.update { it.copy(rows = rows, pages = pages) }
        askNames(key, entries)
    }

    /** Asks for the names the new entries need and nobody asked for yet; a failed read is tried again with a later page. */
    private fun askNames(key: Key, entries: List<AdGuardLogEntry>) {
        if (entries.any { it.deviceId != null && it.deviceName == null }) {
            askOnce(NameKind.Devices, { calls.devices(key.account, key.serverId) }) { names, list ->
                names.copy(devices = list.associate { it.id to it.name })
            }
        }
        if (entries.any { it.source == AdGuardLogSource.Blocklist }) {
            askOnce(NameKind.Blocklists, { calls.blocklists(key.account) }) { names, list ->
                names.copy(blocklists = list.associate { it.id to it.name })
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
        nameJobs += viewModelScope.launch {
            when (val result = read()) {
                is ApiResult.Success -> _state.update { it.copy(names = store(it.names, result.value)) }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    askedNames.remove(kind)
            }
        }
    }

    /** Forget everything of the previous account or server; the chosen filter stays, it is the user's. */
    private fun reset() {
        pageJob?.cancel()
        nameJobs.forEach(Job::cancel)
        nameJobs.clear()
        askedNames.clear()
        loadedFor = null
        next = null
        websiteLogBroken = false
        _state.update { AdGuardLogsUiState(filter = it.filter) }
    }

    private fun Account?.key(): Key? {
        if (this == null || service != DnsService.ADGUARD || !signedIn) return null
        return profileId?.let { Key(id, it) }
    }

    companion object {
        internal const val MAX_PAGES_AT_ONCE = 5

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

private fun productionLogCalls(): AdGuardLogCalls = object : AdGuardLogCalls {
    override suspend fun page(
        account: AccountId,
        serverId: String,
        origin: AdGuardLogOrigin,
        filter: AdGuardLogFilter,
        cursor: String?,
    ) = when (origin) {
        AdGuardLogOrigin.Website -> ApiClient.adGuardWebApiFor(account).logPage(serverId, filter, cursor)
        AdGuardLogOrigin.Official -> ApiClient.adGuardApiFor(account).logPage(serverId, filter, cursor)
    }

    override suspend fun devices(account: AccountId, serverId: String) =
        ApiClient.adGuardApiFor(account).devicesOf(serverId)

    override suspend fun blocklists(account: AccountId) = ApiClient.adGuardApiFor(account).blocklistCatalog()

    override suspend fun services(account: AccountId) = ApiClient.adGuardApiFor(account).webServiceCatalog()
}
