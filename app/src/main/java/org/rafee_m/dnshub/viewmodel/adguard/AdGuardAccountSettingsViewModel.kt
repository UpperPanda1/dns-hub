package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.gate
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.losesWith
import org.rafee_m.dnshub.domain.adguard.pauseEndRisk

/**
 * What AdGuard keeps of the account's requests and for how long, its time zone and the reports by e-mail (plan 2026-12-30-adguard-account-settings,
 * Task 3). One instance serves the account page, the time zones and the pause schedule, so a change on one is on the others.
 *
 * **Nothing is deleted unasked:** a shorter retention deletes at once and for good, so there is no *Undo* to offer. Whether it is shorter is judged by
 * what AdGuard has at that moment, not by what the page shows: the website may have made it longer since.
 *
 * **AdGuard's answer to a change proves nothing** (it also says 200 when it did nothing), so the settings are read again and that decides. When that
 * fails too, nothing is claimed: the page asks again.
 *
 * Nothing loads until the page opens. No polling, no background work.
 *
 * @param phoneSetting the phone's Private DNS setting: whether this phone is behind one of the account's servers.
 * @param writes the app's one set of locks for changes to a server, so that its settings aren't read in the middle of one.
 */
class AdGuardAccountSettingsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardAccountSettingsCalls,
    private val phoneSetting: Flow<AdGuardPhoneSetting>,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardAccountSettingsUiState())
    val state: StateFlow<AdGuardAccountSettingsUiState> = _state.asStateFlow()

    private var loadedFor: AccountId? = null
    private var readJob: Job? = null
    private var changeJob: Job? = null

    /** [AdGuardAccountSettingsUiState.saving] has gone to AdGuard; before that the app only looks. */
    private var sent = false
    private var zonesJob: Job? = null

    init {
        viewModelScope.launch {
            accounts.active.collect { account ->
                val shown = account?.takeIf { it.key() != null }
                if (account.key() != loadedFor) reset(shown) else _state.update { it.copy(account = shown) }
            }
        }
    }

    /** Called when one of the pages appears: reads, quietly when there is something to show already. */
    fun open() {
        val account = accounts.active.value
        val key = account.key()
        if (key != loadedFor) reset(account?.takeIf { key != null })
        loadedFor = key
        if (key != null && _state.value.available) read(key)
    }

    /** Pull-to-refresh, and "Retry". */
    fun refresh() {
        val key = loadedFor ?: return
        if (!_state.value.available) return
        _state.update { it.copy(refreshing = it.settings != null) }
        read(key)
    }

    private fun read(key: AccountId) {
        // What a change leaves behind is read by the change itself.
        if (_state.value.saving != null) return _state.update { it.copy(refreshing = false) }
        readJob?.cancel()
        _state.update { it.copy(loading = it.settings == null, error = null) }
        readJob = viewModelScope.launch {
            val result = calls.read(key)
            _state.update {
                it.copy(
                    settings = (result as? ApiResult.Success)?.value ?: it.settings,
                    loading = false,
                    refreshing = false,
                    error = result.loadError(),
                )
            }
        }
    }

    // --- changing ---

    /** A tap on a switch, a retention or a time zone; ignored while another change or its question is there. */
    fun set(change: AdGuardAccountChange) {
        val key = loadedFor ?: return
        val shown = _state.value
        val settings = shown.settings ?: return
        if (shown.saving != null || shown.question != null || change.isIn(settings)) return
        when (change) {
            is AdGuardAccountChange.LogRetention -> begin(change) { lookWhatIsKept(key, change, change.value) { it.keeping.log } }
            is AdGuardAccountChange.StatisticsRetention -> begin(change) { lookWhatIsKept(key, change, change.value) { it.keeping.statistics } }
            is AdGuardAccountChange.Timezone -> begin(change) { lookWhatIsPaused(key, change) }
            is AdGuardAccountChange.Logging, is AdGuardAccountChange.Reports, is AdGuardAccountChange.Protection -> begin(change) { send(key, change) }
        }
    }

    /** "Reduce" or "Continue anyway". */
    fun confirm() {
        val key = loadedFor ?: return
        val asked = _state.value.question ?: return
        begin(asked.change) { send(key, asked.change) }
    }

    fun dismiss() = _state.update { it.copy(question = null) }

    /**
     * The user went back while the app was still looking, or without answering: nothing was sent, and nothing will be. Else the question would open on
     * the next visit, perhaps days later, over a page that has nothing to do with it, and its button deletes. A change that is on its way goes on.
     */
    fun pageLeft() {
        dismiss()
        if (_state.value.saving == null || sent) return
        changeJob?.cancel()
        _state.update { it.copy(saving = null) }
    }

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    private fun begin(change: AdGuardAccountChange, block: suspend () -> Unit) {
        // Its answer may be from before the change.
        readJob?.cancel()
        sent = false
        _state.update { it.copy(saving = change, question = null, notice = null, loading = false, refreshing = false) }
        changeJob = viewModelScope.launch { block() }
    }

    private fun ask(question: AdGuardAccountQuestion) = _state.update { it.copy(saving = null, question = question) }

    private fun fail(error: AdGuardSettingWriteError) = _state.update { it.copy(saving = null, notice = AdGuardSettingsNotice.Failed(error)) }

    private suspend fun lookWhatIsKept(
        key: AccountId,
        change: AdGuardAccountChange,
        new: AdGuardRetention,
        kept: (AdGuardAccountSettings) -> AdGuardRetention?,
    ) {
        val read = calls.read(key)
        val now = (read as? ApiResult.Success)?.value
        if (now != null) _state.update { it.copy(settings = now, error = null) }
        when {
            // Without a connection the change can't be sent either.
            read.wasNeverSent() -> fail(AdGuardSettingWriteError.Offline)
            now != null && change.isIn(now) -> _state.update { it.copy(saving = null) }
            now?.let(kept).losesWith(new) -> ask(AdGuardAccountQuestion.Deletes(change))
            else -> send(key, change)
        }
    }

    /**
     * The pauses of Parental control follow the account's time zone (DNS answers, 2026-12-30). With another one a pause that runs now can end, and what
     * slept in it wakes: the blocked category "Software" holds AdGuard's own address, so the app couldn't take the change back.
     */
    private suspend fun lookWhatIsPaused(key: AccountId, change: AdGuardAccountChange.Timezone) {
        val phone = phoneSetting.first()
        if (!phone.providerIsAdGuardAccount) return send(key, change)
        val devices = calls.devices(key)
        if (devices.wasNeverSent()) return send(key, change)
        when (val behind = adGuardPhoneBehind(phone, (devices as? ApiResult.Success)?.value)) {
            AdGuardPhoneBehind.NoServer -> send(key, change)
            AdGuardPhoneBehind.Unknown -> ask(AdGuardAccountQuestion.Lockout(change, server = null, byCategory = false))
            is AdGuardPhoneBehind.Server -> {
                val read = writes.run(key, behind.id) { calls.server(key, behind.id) }
                val server = (read as? ApiResult.Success)?.value
                val gate = server?.gate(seesCategories = true)
                val noPauses = server?.parental?.schedule?.all { it.pauses.isEmpty() } == true
                if (read.wasNeverSent() || noPauses || pauseEndRisk(gate, apiHost) == null) return send(key, change)
                val name = _state.value.account?.takeIf { it.profileId == behind.id }?.profileName
                ask(AdGuardAccountQuestion.Lockout(change, name, byCategory = gate != null))
            }
        }
    }

    private suspend fun send(key: AccountId, change: AdGuardAccountChange) {
        sent = true
        val result = calls.change(key, change)
        val reread = calls.read(key)
        val now = (reread as? ApiResult.Success)?.value
        when {
            now != null -> _state.update {
                it.copy(
                    settings = now,
                    error = null,
                    saving = null,
                    notice = if (change.isIn(now)) null else AdGuardSettingsNotice.Failed(result.settingsWriteError()),
                )
            }
            result.wasNeverSent() -> fail(AdGuardSettingWriteError.Offline)
            // It may have happened or not: the page asks again instead of showing one of the two.
            else -> _state.update { it.copy(settings = null, saving = null, error = reread.loadError() ?: AdGuardLoadError.Unknown) }
        }
    }

    // --- time zones ---

    /** Called when their page appears. The list is the same for every account and doesn't change, so it is read once. */
    fun openTimezones() {
        val key = loadedFor ?: return
        val zones = _state.value.zones
        if (!_state.value.available || zones.loading || zones.list != null) return
        _state.update { it.copy(zones = AdGuardTimezones(loading = true)) }
        zonesJob = viewModelScope.launch {
            val result = calls.timezones(key)
            _state.update { it.copy(zones = AdGuardTimezones((result as? ApiResult.Success)?.value, error = result.loadError())) }
        }
    }

    /** A private call that is refused doesn't mean that the account is signed out (CLAUDE.md §11), and signing in again wouldn't help. */
    private fun ApiResult<*>.loadError(): AdGuardLoadError? = when {
        this is ApiResult.Success -> null
        settingsLoadError() == AdGuardLoadError.Offline -> AdGuardLoadError.Offline
        else -> AdGuardLoadError.Unknown
    }

    /** Forget everything of the previous account; what is on its way for it is dropped with its coroutine. */
    private fun reset(account: Account?) {
        readJob?.cancel()
        changeJob?.cancel()
        zonesJob?.cancel()
        loadedFor = null
        _state.value = AdGuardAccountSettingsUiState(account = account)
    }

    private fun Account?.key(): AccountId? = this?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id

    companion object {
        /** The pages use this with the same `viewModel(key = …)`, so they share one instance. */
        const val KEY = "adguard-account-settings"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardAccountSettingsViewModel needs the Application"
                }
                AdGuardAccountSettingsViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionAccountSettingsCalls(),
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
