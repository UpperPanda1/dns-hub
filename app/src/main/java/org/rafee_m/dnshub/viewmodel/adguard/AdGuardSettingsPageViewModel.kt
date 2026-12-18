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
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingId
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

/** The AdGuard calls a settings page makes, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardServerSettingsCalls {
    suspend fun read(account: AccountId, serverId: String): ApiResult<Map<AdGuardSettingId, Boolean?>>
    suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit>
}

/** Why a switch went back; each has its own message (screens design §4.2). */
enum class AdGuardSettingWriteError { Offline, NotAllowed, Gone, TooManyRequests, Unknown }

/** A one-off message for the snackbar, cleared by [AdGuardSettingsPageViewModel.consumeNotice]. */
sealed interface AdGuardSettingsNotice {
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardSettingsNotice
}

/**
 * @param values what each switch shows: AdGuard's last answer, or the value just tapped until the re-read arrives;
 *   `null` when AdGuard sent nothing for it (the switch is then off and can't be changed).
 * @param loaded set once one read worked for the server shown; until then the page shows its spinner or error.
 * @param gone AdGuard says the server doesn't exist (deleted on the website or another phone).
 * @param saving the setting being written now; only one at a time.
 */
data class AdGuardSettingsPageUiState(
    val account: Account? = null,
    val values: Map<AdGuardSettingId, Boolean?> = emptyMap(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val saving: AdGuardSettingId? = null,
    val notice: AdGuardSettingsNotice? = null,
) {
    /** The chosen server's name, for the page's "Server: …" line; `null` while no server is chosen. */
    val serverName: String? get() = account?.takeIf { it.profileId != null }?.profileName
}

/**
 * One page of AdGuard server switches (plan 2026-12-17-adguard-settings-foundation-and-security, Task 2): the
 * Security page first, later pages with their own [rows] from `AdGuardSettingRegistry`.
 *
 * **Loading:** one read of the chosen server's settings per (account, server); opening it again shows what is kept
 * and reads again quietly. Opening a page never writes (AG-24).
 *
 * **Writes** run only on a tap, one at a time on the page. The switch shows the new value at once; then the write and
 * a re-read run together under [writes]' lock for (account, server), so a write from another screen to the same server
 * waits and can't land in between. **The re-read wins** over the write's status (docs/API.md §3.5: a write answered
 * 500 and applied), and also brings whatever changed elsewhere meanwhile. Only when the re-read fails does the status
 * decide. A switch that didn't change goes back, with a message.
 *
 * Every answer is checked against the (account, server) it was asked for; an answer for a server no longer shown is
 * dropped, so another server's or account's values can never appear here.
 */
class AdGuardSettingsPageViewModel(
    private val rows: List<AdGuardBooleanSetting>,
    private val accounts: AccountRepository,
    private val calls: AdGuardServerSettingsCalls,
    private val writes: AdGuardServerWrites,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardSettingsPageUiState())
    val state: StateFlow<AdGuardSettingsPageUiState> = _state.asStateFlow()

    private data class Key(val account: AccountId, val serverId: String)

    private var loadedFor: Key? = null
    private var loadJob: Job? = null
    private var writeJob: Job? = null

    /** Called when the page appears: loads only if nothing is kept for this account and server. */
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
            // Shown again (back from another page, or changed on the website meanwhile): read again, quietly.
            refresh()
            return
        }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account, loading = true, error = null, gone = false) }
        load(key)
    }

    /** Pull-to-refresh: asks again, keeping what is shown until the answer arrives. Ignored while a write runs. */
    fun refresh() {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.loading || shown.refreshing || shown.saving != null) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(key)
    }

    /** Sets [setting] to [value]; ignored for a row of another page, an unknown value, or while a write runs. */
    fun set(setting: AdGuardBooleanSetting, value: Boolean) {
        val key = loadedFor ?: return
        val shown = _state.value
        if (setting !in rows || shown.saving != null || shown.loading || !shown.loaded) return
        val before = shown.values[setting.id] ?: return
        if (before == value) return
        loadJob?.cancel()
        _state.update { it.copy(saving = setting.id, refreshing = false, values = it.values + (setting.id to value)) }
        writeJob = viewModelScope.launch {
            val (result, reread) = writes.run(key.account, key.serverId) {
                val result = calls.write(key.account, key.serverId, setting, value)
                result to calls.read(key.account, key.serverId)
            }
            if (loadedFor != key) return@launch
            val fresh = (reread as? ApiResult.Success)?.value?.filterKeys { id -> rows.any { it.id == id } }
            val applied = fresh?.get(setting.id)?.let { it == value } ?: (result is ApiResult.Success)
            _state.update { state ->
                state.copy(
                    saving = null,
                    values = fresh ?: (state.values + (setting.id to if (applied) value else before)),
                )
            }
            if (!applied) fail(result)
        }
    }

    /** After the page showed [AdGuardSettingsPageUiState.notice]. */
    fun consumeNotice() = _state.update { it.copy(notice = null) }

    private fun load(key: Key) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = calls.read(key.account, key.serverId)
            if (loadedFor != key) return@launch
            val gone = result.adGuardProblem() == AdGuardProblem.NotFound
            _state.update { state ->
                val fresh = (result as? ApiResult.Success)?.value?.filterKeys { id -> rows.any { it.id == id } }
                state.copy(
                    loading = false,
                    refreshing = false,
                    values = fresh ?: state.values.takeUnless { gone }.orEmpty(),
                    loaded = (state.loaded || fresh != null) && !gone,
                    gone = gone,
                    error = loadError(result),
                )
            }
        }
    }

    /** Forget everything kept for the previous account or server. */
    private fun reset() {
        loadJob?.cancel()
        writeJob?.cancel()
        loadedFor = null
        _state.update { AdGuardSettingsPageUiState() }
    }

    private fun fail(result: ApiResult<*>) {
        // The token authenticator already signed the account out (CLAUDE.md §11): the page offers "Sign in".
        if (result.adGuardProblem() == AdGuardProblem.Expired) {
            return _state.update { it.copy(error = AdGuardLoadError.SignedOut) }
        }
        _state.update { it.copy(notice = AdGuardSettingsNotice.Failed(result.writeError())) }
    }

    private fun ApiResult<*>.writeError(): AdGuardSettingWriteError = when (adGuardProblem()) {
        AdGuardProblem.Offline -> AdGuardSettingWriteError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden, AdGuardProblem.PlanRequired ->
            AdGuardSettingWriteError.NotAllowed
        AdGuardProblem.NotFound -> AdGuardSettingWriteError.Gone
        AdGuardProblem.TooManyRequests -> AdGuardSettingWriteError.TooManyRequests
        is AdGuardProblem.Invalid, is AdGuardProblem.LimitReached, AdGuardProblem.Unknown, null ->
            AdGuardSettingWriteError.Unknown
    }

    private fun loadError(result: ApiResult<*>): AdGuardLoadError? = when (result.adGuardProblem()) {
        null, AdGuardProblem.NotFound -> null
        AdGuardProblem.Offline -> AdGuardLoadError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardLoadError.SignedOut
        else -> AdGuardLoadError.Unknown
    }

    companion object {
        /** A factory for the page showing [rows]; give each page its own `viewModel(key = …)`. */
        fun factory(rows: List<AdGuardBooleanSetting>): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardSettingsPageViewModel needs the Application"
                }
                AdGuardSettingsPageViewModel(
                    rows = rows,
                    accounts = AccountRepositories.getInstance(application),
                    calls = object : AdGuardServerSettingsCalls {
                        // The page shows on/off rows, so it keeps the registry's values of the full snapshot.
                        override suspend fun read(
                            account: AccountId,
                            serverId: String,
                        ): ApiResult<Map<AdGuardSettingId, Boolean?>> =
                            when (val result = ApiClient.adGuardApiFor(account).serverSettings(serverId)) {
                                is ApiResult.Success ->
                                    ApiResult.Success(AdGuardSettingRegistry.read(result.value), result.status)
                                is ApiResult.ServerFailure -> result
                                is ApiResult.NetworkFailure -> result
                                is ApiResult.SerializationFailure -> result
                            }

                        override suspend fun write(
                            account: AccountId,
                            serverId: String,
                            setting: AdGuardBooleanSetting,
                            value: Boolean,
                        ) = ApiClient.adGuardApiFor(account).setServerSetting(serverId, setting, value)
                    },
                    writes = ApiClient.adGuardServerWrites,
                )
            }
        }
    }
}
