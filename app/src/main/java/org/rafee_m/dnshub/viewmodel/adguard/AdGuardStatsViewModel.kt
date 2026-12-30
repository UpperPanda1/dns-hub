package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.forStatsPick
import org.rafee_m.dnshub.domain.adguard.statsQuery
import org.rafee_m.dnshub.domain.adguard.within

/**
 * The Stats tab of the active AdGuard account (plan 2026-12-23-adguard-stats, Task 4). It reads one question at a time (period,
 * servers, devices, countries): a new one cancels the one on its way, so an old answer can never land under a new heading.
 *
 * Password sign-ins read the website's call and fall back to the official ones ([webFallback]), API keys read those directly.
 *
 * Answers are kept while the tab stays open, so going back to a period is instant; opening the tab again or pulling down reads
 * anew.
 *
 * On top of the tab a page can be open ([AdGuardStatsPages]). It shares the period and the filters; while it is open only its list
 * is read, and the tab asks again when the page closes, if there is something new to ask.
 */
class AdGuardStatsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardStatsCalls,
) : ViewModel() {

    private data class Key(val account: AccountId, val serverId: String)

    private val _state = MutableStateFlow(AdGuardStatsUiState())
    val state: StateFlow<AdGuardStatsUiState> = _state.asStateFlow()

    private var loadedFor: Key? = null
    private var readJob: Job? = null
    private val sideJobs = mutableListOf<Job>()
    private var keepingJob: Job? = null
    private val answers = mutableMapOf<AdGuardStatsQuery, AdGuardStats>()
    private var websiteBroken = false
    private var websiteCompaniesBroken = false

    /** What the tab's numbers answer, or will once they are there. */
    private var asked: AdGuardStatsQuery? = null

    /** The open page was refreshed: the tab's numbers are older than what the user just saw. */
    private var olderThanPage = false

    private val pages = AdGuardStatsPages(_state, viewModelScope, ::pageQuestion, ::pageAnswer)
    private var askedBlocklists = false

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
     * Called when the tab appears: reads, or shows the kept numbers and reads them again.
     *
     * @param restored Android only recreated the screen (rotation): what is there stays as it is.
     */
    fun open(restored: Boolean = false) {
        val account = accounts.active.value
        val key = account.key()
        if (key == null) {
            reset()
            return
        }
        if (key != loadedFor) {
            if (loadedFor != null) reset()
            loadedFor = key
            _state.update { it.copy(account = account) }
            read()
        } else if (!restored) {
            refresh()
        }
    }

    /**
     * Shows [servers]' numbers of [span] and nothing narrower: what a tap on Home asks for (plan 2026-12-24-adguard-home). Called
     * before the tab appears, so it must not wait for [open]; like [AdGuardLogsViewModel.show].
     */
    fun show(span: AdGuardStatsSpan, servers: AdGuardLogServers) {
        val account = accounts.active.value
        val key = account.key() ?: return
        // First forget another account's or server's numbers: `reset` would also forget the new filter.
        if (loadedFor != null && key != loadedFor) reset()
        loadedFor = key
        pages.show(null)
        _state.update { it.copy(account = account, span = span, filter = AdGuardLogFilter(servers = servers), draft = null) }
        ask()
        // What is kept may have been changed in Settings since, and [open] asks nothing while this is being read.
        askKeeping(key)
    }

    /** Pull-to-refresh, and "Retry": the question on screen again. The numbers of the other periods are forgotten, they are as old. */
    fun refresh() {
        if (loadedFor == null) return
        // Whatever was kept for another period is as old as what is on screen.
        answers.clear()
        if (_state.value.page != null) {
            olderThanPage = true
            pages.refresh()
            loadedFor?.let(::askKeeping)
            return
        }
        pages.forget()
        if (readJob?.isActive != true) read()
    }

    // --- the pages ---

    fun openPage(page: AdGuardStatsPage) {
        if (loadedFor != null && page != _state.value.page) pages.show(page)
    }

    /** Back: from one country's companies to the destinations, else to the tab. */
    fun closePage() {
        val page = _state.value.page ?: return
        pages.show(page.parent)
        if (page.parent != null) return
        val key = loadedFor ?: return
        if (asked != question(key)) {
            ask()
        } else if (olderThanPage && readJob?.isActive != true) {
            // Not `refresh`: the page's rows are the newer ones and stay.
            read()
        }
        olderThanPage = false
    }

    fun setCompanySort(sort: AdGuardCompanySort) = pages.sort(sort)

    private fun pageQuestion(page: AdGuardStatsPage): AdGuardStatsQuery? {
        val query = loadedFor?.let(::question) ?: return null
        val country = (page as? AdGuardStatsPage.Companies)?.country ?: return query
        return query.copy(countries = listOf(country))
    }

    private suspend fun pageAnswer(page: AdGuardStatsPage, query: AdGuardStatsQuery): ApiResult<AdGuardStatsList> {
        val account = requireNotNull(loadedFor) { "a page without an account" }.account
        return when (page) {
            AdGuardStatsPage.Destinations -> calls.destinations(account, query).asList(AdGuardStatsList::Destinations)
            is AdGuardStatsPage.Companies -> companies(account, query).asList(AdGuardStatsList::Companies)
        }
    }

    private suspend fun companies(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardCompanies> {
        if (accounts.active.value?.hasAdGuardWebApi == true && !websiteCompaniesBroken) {
            val result = calls.websiteCompanies(account, query)
            when (result.webFallback()) {
                AdGuardWebFallback.None -> return result
                AdGuardWebFallback.Once -> Unit
                AdGuardWebFallback.Always -> websiteCompaniesBroken = true
            }
        }
        return calls.officialCompanies(account, query)
    }

    private fun <T> ApiResult<T>.asList(list: (T) -> AdGuardStatsList): ApiResult<AdGuardStatsList> = when (this) {
        is ApiResult.Success -> ApiResult.Success(list(value), status)
        is ApiResult.ServerFailure -> this
        is ApiResult.NetworkFailure -> this
        is ApiResult.SerializationFailure -> this
    }

    // --- the question ---

    fun setSpan(span: AdGuardStatsSpan) {
        if (span == _state.value.span) return
        _state.update { it.copy(span = span) }
        ask()
    }

    /** A chip's ✕, "Reset filters". */
    fun setFilter(filter: AdGuardLogFilter) {
        if (filter == _state.value.filter) return
        _state.update { it.copy(filter = filter) }
        ask()
    }

    /**
     * The log's filter for the requests behind a number; `null` when that row leads nowhere, or while the numbers on screen are
     * still those of the question before.
     */
    fun logFilter(pick: AdGuardStatsPick, onlyBlocked: Boolean = false): AdGuardLogFilter? {
        val state = _state.value
        if (if (state.page == null) state.outdated else state.list.outdated) return null
        // One country's companies: the log must be about that country too.
        val country = (state.page as? AdGuardStatsPage.Companies)?.country
        val filter = if (country == null) state.filter else state.filter.copy(countries = setOf(country))
        val since = if (state.page == null) state.stats?.sinceMillis else state.list.list?.sinceMillis
        return filter.forStatsPick(pick, state.span, state.website, onlyBlocked, since)
    }

    // --- the Filters sheet, as in the Logs tab ---

    /** Opens the sheet. Its choices are read again each time: devices and servers change in this app. */
    fun openFilters() = _state.update { it.copy(draft = it.filter, choices = emptyMap()) }

    /** Changes the open sheet's draft; other servers have other devices and countries. */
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
        setFilter(draft)
    }

    /** Reads what one page of the sheet offers, unless it is there already or on its way. */
    fun loadChoices(kind: AdGuardLogChoiceKind) {
        val key = loadedFor ?: return
        val draft = _state.value.draft ?: return
        when (_state.value.choices[kind]) {
            AdGuardLogChoices.Loading, is AdGuardLogChoices.Ready -> return
            AdGuardLogChoices.Failed, null -> Unit
        }
        val servers = draft.statsQuery(_state.value.span, key.serverId).serverIds
        _state.update { it.copy(choices = it.choices + (kind to AdGuardLogChoices.Loading)) }
        sideJobs += viewModelScope.launch {
            val result = when (kind) {
                AdGuardLogChoiceKind.Servers -> calls.servers(key.account).toChoices { AdGuardLogChoice(it.id, it.name) }
                AdGuardLogChoiceKind.Devices -> calls.devices(key.account, servers).toChoices { AdGuardLogChoice(it.id, it.name) }
                AdGuardLogChoiceKind.Countries -> calls.countries(key.account, servers).toChoices { it }
                // Statistics can't be narrowed to these; the sheet doesn't offer them.
                AdGuardLogChoiceKind.Contents, AdGuardLogChoiceKind.Companies -> AdGuardLogChoices.Ready(emptyList())
            }
            _state.update { state ->
                // The sheet was closed, or other servers were chosen, while this was on its way.
                val current = state.draft?.servers == draft.servers && state.choices[kind] == AdGuardLogChoices.Loading
                if (current) state.copy(choices = state.choices + (kind to result)) else state
            }
        }
    }

    // --- reading ---

    private fun question(key: Key): AdGuardStatsQuery = _state.value.let { it.filter.statsQuery(it.span, key.serverId) }

    /** Another question: from the kept answers if possible, else the old numbers stay, marked, until the new ones are there. */
    private fun ask() {
        val key = loadedFor ?: return
        if (_state.value.page != null) {
            // The tab is out of sight: it asks when the page closes, if its question is still another one then.
            pages.ask()
            return
        }
        val kept = answers[question(key)]
        if (kept == null) {
            _state.update { it.copy(outdated = it.stats != null) }
            read()
        } else {
            readJob?.cancel()
            asked = question(key)
            _state.update { it.copy(stats = kept, outdated = false, loading = false, refreshing = false, error = null) }
        }
    }

    private fun read() {
        val key = loadedFor ?: return
        readJob?.cancel()
        val query = question(key)
        asked = query
        _state.update {
            val again = it.stats != null && !it.outdated
            it.copy(loading = !again, refreshing = again, error = null)
        }
        // With a refresh, and as long as something is wrong with it: the user may just have changed it.
        if (_state.value.let { it.refreshing || it.keeping == null || it.counting != null }) askKeeping(key)
        readJob = viewModelScope.launch {
            when (val result = answer(key, query)) {
                is ApiResult.Success -> {
                    answers[query] = result.value
                    _state.update { it.copy(stats = result.value, outdated = false, loading = false, refreshing = false) }
                    askMore(key, result.value)
                }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> _state.update {
                    it.copy(
                        // Numbers of another question must not stand under this one's heading.
                        stats = if (it.outdated) null else it.stats,
                        outdated = false,
                        loading = false,
                        refreshing = false,
                        error = result.settingsLoadError() ?: AdGuardLoadError.Unknown,
                    )
                }
            }
        }
    }

    private suspend fun answer(key: Key, query: AdGuardStatsQuery): ApiResult<AdGuardStats> {
        if (accounts.active.value?.hasAdGuardWebApi == true && !websiteBroken) {
            val result = calls.website(key.account, query)
            when (result.webFallback()) {
                AdGuardWebFallback.None -> return result
                AdGuardWebFallback.Once -> Unit
                AdGuardWebFallback.Always -> websiteBroken = true
            }
        }
        return calls.official(key.account, query)
    }

    /**
     * What AdGuard keeps of this account, beside the numbers: they don't wait for it, and without an answer nothing is said. A period that
     * isn't kept shows the same numbers as the longest that is, under a name that promises more: so that one is shown instead.
     */
    private fun askKeeping(key: Key) {
        if (!_state.value.website) return
        keepingJob?.cancel()
        keepingJob = viewModelScope.launch {
            val result = calls.keeping(key.account)
            if (result !is ApiResult.Success) return@launch
            _state.update { it.copy(keeping = result.value) }
            setSpan(_state.value.span.within(result.value.statistics))
        }
    }

    /** What only some answers need: names of blocklists. */
    private fun askMore(key: Key, stats: AdGuardStats) {
        if (!askedBlocklists && !stats.blocklists.isNullOrEmpty()) {
            askedBlocklists = true
            sideJobs += viewModelScope.launch {
                when (val result = calls.blocklists(key.account)) {
                    is ApiResult.Success -> _state.update { state -> state.copy(blocklists = result.value.associate { it.id to it.name }) }
                    is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> askedBlocklists = false
                }
            }
        }
    }

    /** Forget everything of the previous account or server. The period and the order stay, they are the user's way of reading; ids can't (F5 of the log). */
    private fun reset() {
        readJob?.cancel()
        keepingJob?.cancel()
        sideJobs.forEach(Job::cancel)
        sideJobs.clear()
        answers.clear()
        loadedFor = null
        websiteBroken = false
        websiteCompaniesBroken = false
        asked = null
        olderThanPage = false
        pages.reset()
        askedBlocklists = false
        _state.update { AdGuardStatsUiState(span = it.span, companySort = it.companySort) }
    }

    private fun Account?.key(): Key? {
        if (this == null || service != DnsService.ADGUARD || !signedIn) return null
        return profileId?.let { Key(id, it) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardStatsViewModel needs the Application"
                }
                AdGuardStatsViewModel(AccountRepositories.getInstance(application), productionStatsCalls())
            }
        }
    }
}
