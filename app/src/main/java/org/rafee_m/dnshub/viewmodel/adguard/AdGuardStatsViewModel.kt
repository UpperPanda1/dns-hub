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
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.forStatsPick
import org.rafee_m.dnshub.domain.adguard.statsQuery

/**
 * The Stats tab of the active AdGuard account (plan 2026-12-23-adguard-stats, Task 4). It reads one question at a time (period,
 * servers, devices, countries): a new one cancels the one on its way, so an old answer can never land under a new heading.
 *
 * Password sign-ins read the website's call and fall back to the official ones ([webFallback]), API keys read those directly.
 *
 * Answers are kept while the tab stays open, so going back to a period is instant; opening the tab again or pulling down reads
 * anew.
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
    private val answers = mutableMapOf<AdGuardStatsQuery, AdGuardStats>()
    private var websiteBroken = false
    private var askedBlocklists = false
    private var askedIfKept = false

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
        _state.update { it.copy(account = account, span = span, filter = AdGuardLogFilter(servers = servers), draft = null) }
        ask()
    }

    /** Pull-to-refresh, and "Retry": the question on screen again. The numbers of the other periods are forgotten, they are as old. */
    fun refresh() {
        if (loadedFor == null || readJob?.isActive == true) return
        answers.clear()
        read()
    }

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
    fun logFilter(pick: AdGuardStatsPick): AdGuardLogFilter? =
        _state.value.takeUnless { it.outdated }?.let { it.filter.forStatsPick(pick, it.span, it.website) }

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
        val kept = answers[question(key)]
        if (kept == null) {
            _state.update { it.copy(outdated = it.stats != null) }
            read()
        } else {
            readJob?.cancel()
            _state.update { it.copy(stats = kept, outdated = false, loading = false, refreshing = false, error = null) }
        }
    }

    private fun read() {
        val key = loadedFor ?: return
        readJob?.cancel()
        val query = question(key)
        _state.update {
            val again = it.stats != null && !it.outdated
            it.copy(loading = !again, refreshing = again, error = null)
        }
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

    /** What only some answers need: names of blocklists, and whether zero means "switched off". */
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
        if (stats.requests > 0) {
            askedIfKept = false
            _state.update { it.copy(statisticsOff = false) }
        } else if (_state.value.website && (!askedIfKept || _state.value.statisticsOff)) {
            // Also again while it says "off": the user may just have switched them on on the website.
            askedIfKept = true
            sideJobs += viewModelScope.launch {
                when (val result = calls.areStatisticsKept(key.account)) {
                    is ApiResult.Success -> _state.update { it.copy(statisticsOff = result.value == false) }
                    is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> askedIfKept = false
                }
            }
        }
    }

    /** Forget everything of the previous account or server. The period stays, it is the user's way of reading; ids can't (F5 of the log). */
    private fun reset() {
        readJob?.cancel()
        sideJobs.forEach(Job::cancel)
        sideJobs.clear()
        answers.clear()
        loadedFor = null
        websiteBroken = false
        askedBlocklists = false
        askedIfKept = false
        _state.update { AdGuardStatsUiState(span = it.span) }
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
