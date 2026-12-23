package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.account.AccountAdmission
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.SaveSignInResult
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountStore
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardSignInAuth
import org.rafee_m.dnshub.data.adguard.account.AdGuardSignInProbe
import org.rafee_m.dnshub.data.adguard.account.ApiAdGuardSignInProbe
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardSignInOutcome
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.network.FixedAdGuardCredentialSource
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** How the user signs in: AdGuard e-mail and password (all features), or an API key (screens design §4.3). */
enum class AdGuardSignInMode { Password, ApiKey }

/** The two pages of the sign-in: the form, then "which server do you want to configure?". */
enum class AdGuardSignInStep { Credentials, Server }

/** What went wrong, each with its own message on the page (never AdGuard's own text, CLAUDE.md §9). */
enum class AdGuardSignInError {
    InvalidCredentials,
    InvalidCode,
    InvalidKey,
    TooManyAttempts,
    Offline,
    NoServers,
    LimitReached,
    StorageFailed,
    Unknown,
}

/** One-off results for the screen: close the sign-in. */
sealed interface AdGuardSignInEvent {
    data object Finished : AdGuardSignInEvent
    data object Cancelled : AdGuardSignInEvent
}

/**
 * Everything the sign-in pages show. Secrets ([password], [code], [apiKey]) live **only** here, in memory: never in
 * `rememberSaveable` or a `SavedStateHandle`, which Android writes to disk (CLAUDE.md §11).
 */
data class AdGuardSignInUiState(
    val step: AdGuardSignInStep = AdGuardSignInStep.Credentials,
    val mode: AdGuardSignInMode = AdGuardSignInMode.Password,
    val email: String = "",
    val password: String = "",
    val code: String = "",
    val apiKey: String = "",
    val needsCode: Boolean = false,
    val submitting: Boolean = false,
    val error: AdGuardSignInError? = null,
    val servers: List<AdGuardServer> = emptyList(),
    val selectedServerId: String? = null,
) {
    /** The bottom button of the form is enabled only for a complete form and while nothing runs. */
    val canSubmit: Boolean
        get() = step == AdGuardSignInStep.Credentials && !submitting && when (mode) {
            AdGuardSignInMode.Password ->
                email.isNotBlank() && password.isNotEmpty() && (!needsCode || code.length == CODE_LENGTH)
            AdGuardSignInMode.ApiKey -> apiKey.isNotBlank()
        }

    val canFinish: Boolean
        get() = step == AdGuardSignInStep.Server && !submitting && servers.any { it.id == selectedServerId }

    override fun toString(): String =
        "AdGuardSignInUiState(step=$step, mode=$mode, needsCode=$needsCode, submitting=$submitting, error=$error)"
}

/** AdGuard's 2FA codes are 6 digits (authenticator app). */
const val CODE_LENGTH = 6

/**
 * Adds an AdGuard DNS account (screens design §7.2, plan Slice 7).
 *
 * The flow: the form (password, with a 2FA code if AdGuard asks for one, or an API key) → a credential → a **probe**
 * reads the login's e-mail and servers with that credential, before anything is stored → the user picks the server
 * to configure → [finish] stores the account (encrypted, `AccountRepository`) and makes it the active one.
 *
 * Why a plain [ViewModel] with constructor parameters (CLAUDE.md §8): the JVM test builds it with fakes. The app
 * builds it through [factory].
 *
 * @param appScope a scope that outlives this ViewModel, for revoking an unused token after the user left: the
 *   ViewModel's own `viewModelScope` is cancelled exactly then.
 * @param target the account to sign in again (a signed-out AdGuard account), or `null` to add one.
 */
class AdGuardSignInViewModel(
    private val auth: AdGuardSignInAuth,
    private val probeFactory: (AdGuardCredential) -> AdGuardSignInProbe,
    private val store: AdGuardAccountStore,
    private val appScope: CoroutineScope,
    private val target: AccountId?,
) : ViewModel() {

    /** Signing in again starts with the account's e-mail, so the user only types the password (as for NextDNS). */
    private val _state = MutableStateFlow(
        AdGuardSignInUiState(email = target?.let(store::account)?.email.orEmpty()),
    )
    val state: StateFlow<AdGuardSignInUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<AdGuardSignInEvent>(extraBufferCapacity = 1)
    val events: Flow<AdGuardSignInEvent> = _events.asSharedFlow()

    /** The checked, not yet stored sign-in while the server page is open. */
    private var pending: Pending? = null

    /**
     * The account is being written. From here on the sign-in is no longer "unused": leaving must not revoke it, or the
     * account would be stored with a token AdGuard already refuses. It takes a moment, so back simply waits.
     */
    private var saving = false

    /** @param known the account on this phone that this sign-in belongs to, if there is one. */
    private class Pending(val probe: AdGuardSignInProbe, val email: String?, val known: Account?)

    fun setMode(mode: AdGuardSignInMode) = _state.update { it.copy(mode = mode, error = null, needsCode = false, code = "") }

    fun onEmailChanged(value: String) = _state.update { it.copy(email = value, error = null) }

    fun onPasswordChanged(value: String) = _state.update { it.copy(password = value, error = null) }

    /** Keeps digits only, at most 6: a pasted "123 456" still works. */
    fun onCodeChanged(value: String) =
        _state.update { it.copy(code = value.filter(Char::isDigit).take(CODE_LENGTH), error = null) }

    fun onApiKeyChanged(value: String) = _state.update { it.copy(apiKey = value, error = null) }

    /**
     * Sends the form. **Single-flight:** [AdGuardSignInUiState.submitting] is set before the coroutine starts, so a
     * second tap (or the keyboard's Done right after the button) sends nothing.
     */
    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            when (current.mode) {
                AdGuardSignInMode.Password -> submitPassword(current)
                AdGuardSignInMode.ApiKey -> {
                    // Keys contain no spaces; a pasted key often carries a space or a line break.
                    val key = current.apiKey.filterNot(Char::isWhitespace)
                    probe(AdGuardCredential.ApiKey(key))
                }
            }
        }
    }

    private suspend fun submitPassword(form: AdGuardSignInUiState) {
        val code = form.code.takeIf { form.needsCode }
        when (val outcome = auth.signInWithPassword(form.email.trim(), form.password, code)) {
            is AdGuardSignInOutcome.Success -> probe(outcome.credential)
            // The password is kept (plan R3): AdGuard wants the same request again, with the code.
            AdGuardSignInOutcome.TwoFactorRequired ->
                _state.update { it.copy(submitting = false, needsCode = true, code = "") }
            AdGuardSignInOutcome.InvalidCode ->
                _state.update { it.copy(submitting = false, code = "", error = AdGuardSignInError.InvalidCode) }
            AdGuardSignInOutcome.InvalidCredentials -> failForm(AdGuardSignInError.InvalidCredentials)
            AdGuardSignInOutcome.TooManyAttempts -> failForm(AdGuardSignInError.TooManyAttempts)
            AdGuardSignInOutcome.Offline -> failForm(AdGuardSignInError.Offline)
            AdGuardSignInOutcome.Unknown -> failForm(AdGuardSignInError.Unknown)
        }
    }

    /** Back to the form with [error]; the password and code are cleared after every failed attempt (CLAUDE.md §11). */
    private fun failForm(error: AdGuardSignInError) = _state.update {
        it.copy(submitting = false, password = "", code = "", needsCode = false, error = error)
    }

    /** Reads the e-mail (also proves an API key works), checks the account limit, then loads the servers. */
    private suspend fun probe(credential: AdGuardCredential) {
        val probe = probeFactory(credential)
        val email = when (val result = probe.email()) {
            is ApiResult.Success -> result.value
            is ApiResult.ServerFailure -> {
                revoke(credential)
                return failForm(
                    if (credential is AdGuardCredential.ApiKey && result.status in AUTH_FAILURES) {
                        AdGuardSignInError.InvalidKey
                    } else {
                        AdGuardSignInError.Unknown
                    },
                )
            }
            is ApiResult.NetworkFailure -> {
                revoke(credential)
                return failForm(AdGuardSignInError.Offline)
            }
            is ApiResult.SerializationFailure -> {
                revoke(credential)
                return failForm(AdGuardSignInError.Unknown)
            }
        }
        val stored = AccountCredential.AdGuard(probe.credential() ?: credential)
        val known = when (val admission = store.admission(DnsService.ADGUARD, email, stored, target)) {
            AccountAdmission.LimitReached -> {
                revoke(credential)
                return failForm(AdGuardSignInError.LimitReached)
            }
            AccountAdmission.New -> null
            is AccountAdmission.Existing -> store.account(admission.id)
        }
        pending = Pending(probe, email, known)
        _state.update {
            it.copy(step = AdGuardSignInStep.Server, password = "", code = "", needsCode = false, apiKey = "")
        }
        loadServers(probe)
    }

    /** Tries the server list again after it failed (offline on the server page). */
    fun retryServers() {
        val probe = pending?.probe ?: return
        if (_state.value.submitting) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch { loadServers(probe) }
    }

    private suspend fun loadServers(probe: AdGuardSignInProbe) {
        when (val result = probe.servers()) {
            is ApiResult.Success -> {
                val servers = result.value
                val known = pending?.known
                // The server this account configured before, if it still exists: signing in again must not change it.
                val remembered = servers.firstOrNull { it.id == known?.profileId }?.id
                _state.update { state ->
                    state.copy(
                        submitting = false,
                        servers = servers,
                        // Else the default server (the list is sorted so), as AdGuard's own dashboard does.
                        selectedServerId = remembered
                            ?: servers.firstOrNull { it.isDefault }?.id
                            ?: servers.firstOrNull()?.id,
                        error = if (servers.isEmpty()) AdGuardSignInError.NoServers else null,
                    )
                }
                // "Sign in again" with nothing left to choose is done, as for NextDNS (`ProviderLoginFlow`).
                if (remembered != null && known?.id == target) finish()
            }
            is ApiResult.NetworkFailure ->
                _state.update { it.copy(submitting = false, error = AdGuardSignInError.Offline) }
            is ApiResult.ServerFailure, is ApiResult.SerializationFailure ->
                _state.update { it.copy(submitting = false, error = AdGuardSignInError.Unknown) }
        }
    }

    fun selectServer(id: String) = _state.update { state ->
        if (state.servers.any { it.id == id }) state.copy(selectedServerId = id) else state
    }

    /** Stores the account, makes it active and remembers the chosen server. Never touches Private DNS (S2). */
    fun finish() {
        val current = _state.value
        val pending = pending ?: return
        if (!current.canFinish) return
        val server = current.servers.first { it.id == current.selectedServerId }
        val credential = pending.probe.credential()
            ?: return _state.update { it.copy(error = AdGuardSignInError.Unknown) }
        saving = true
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val result = store.saveSignIn(
                service = DnsService.ADGUARD,
                email = pending.email,
                credential = AccountCredential.AdGuard(credential),
                activate = true,
                target = target,
            )
            saving = false
            when (result) {
                is SaveSignInResult.Saved -> {
                    this@AdGuardSignInViewModel.pending = null
                    revokeReplaced(result.replaced, credential)
                    store.setProfile(result.id, server.id, server.name)
                    _state.update { it.copy(submitting = false) }
                    _events.tryEmit(AdGuardSignInEvent.Finished)
                }
                SaveSignInResult.LimitReached ->
                    _state.update { it.copy(submitting = false, error = AdGuardSignInError.LimitReached) }
                SaveSignInResult.StorageFailed ->
                    _state.update { it.copy(submitting = false, error = AdGuardSignInError.StorageFailed) }
            }
        }
    }

    /** From the server page back to the form: the unused token pair is revoked; the user signs in again. */
    fun back() {
        if (saving) return
        if (_state.value.step != AdGuardSignInStep.Server) return cancel()
        revokePending()
        _state.update { AdGuardSignInUiState(mode = it.mode, email = it.email) }
    }

    /** Leaves the sign-in without adding anything. */
    fun cancel() {
        if (saving) return
        revokePending()
        _state.update { it.copy(password = "", code = "", apiKey = "", submitting = false) }
        _events.tryEmit(AdGuardSignInEvent.Cancelled)
    }

    private fun revokePending() {
        val credential = pending?.probe?.credential()
        pending = null
        credential?.let(::revoke)
    }

    /**
     * A token pair the app won't store is revoked at AdGuard, so no usable sign-in is left behind on the account.
     * An API key is the user's own and is never revoked by the app. Runs in [appScope]: this may be called while the
     * ViewModel is being destroyed.
     */
    private fun revoke(credential: AdGuardCredential) {
        if (credential !is AdGuardCredential.OAuth) return
        appScope.launch { auth.revoke(credential.refreshToken) }
    }

    /**
     * The account was still signed in: its old token pair would keep working at AdGuard for days. Ended only now that
     * the new one is stored. Not when both are the same pair (a refresh keeps the refresh token).
     */
    private fun revokeReplaced(replaced: AccountCredential?, new: AdGuardCredential) {
        val old = (replaced as? AccountCredential.AdGuard)?.value as? AdGuardCredential.OAuth ?: return
        if (old.refreshToken != (new as? AdGuardCredential.OAuth)?.refreshToken) revoke(old)
    }

    /** The system destroys the ViewModel (screen closed, not rotated): don't leave an unused token behind. */
    override fun onCleared() {
        if (!saving) revokePending()
        _state.value = AdGuardSignInUiState()
    }

    companion object {
        private val AUTH_FAILURES = setOf(401, 403)

        /** Builds the ViewModel with the app's real objects (`ViewModelProvider.Factory`). */
        fun factory(target: AccountId?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardSignInViewModel needs the Application"
                }
                AdGuardSignInViewModel(
                    auth = ApiClient.adGuardAuthRepository,
                    probeFactory = { credential ->
                        val source = FixedAdGuardCredentialSource(credential)
                        ApiAdGuardSignInProbe(ApiClient.adGuardProbeApi(source), source)
                    },
                    store = AccountRepositories.getInstance(application),
                    appScope = AppRuntimeRepositories.appScope,
                    target = target,
                )
            }
        }
    }
}
