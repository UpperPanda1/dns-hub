package org.rafee_m.dnshub.viewmodel

import android.app.Application
import android.util.Patterns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import org.rafee_m.dnshub.data.account.AccountAdmission
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsAuthRepository
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsLoginFailure
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsLoginField
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsLoginMode
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsLoginOutcome
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsLoginUiState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.nextdns.auth.fieldErrors
import org.rafee_m.dnshub.data.nextdns.auth.isValidTwoFactorCode
import org.rafee_m.dnshub.data.nextdns.profile.NextDnsProfileRepository
import org.rafee_m.dnshub.domain.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The NextDNS sign-in, for all three [ProviderLoginPurpose]s.
 *
 * The purpose arrives as an intent extra: `ComponentActivity` hands its intent extras to the
 * [SavedStateHandle] as default arguments (read in androidx.activity 1.8.2's `getDefaultViewModelCreationExtras`),
 * so the ViewModel reads it without a custom factory. The onboarding screen opens the same ViewModel without an
 * extra, which means [ProviderLoginPurpose.SetUp].
 */
class ProviderLoginViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    private val purpose =
        ProviderLoginPurpose.fromStorage(savedStateHandle[ProviderLoginPurpose.EXTRA])
    private val accounts = AccountRepositories.getInstance(application)
    private val profileRepository = NextDnsProfileRepository(application)
    private val authRepository = NextDnsAuthRepository(application)
    private val flow = ProviderLoginFlow(purpose)
    private val sessionManager = NextDnsSessionManager.getInstance(application)
    private var resumeRequested = false

    /** Signing in again is always for the active account (the one whose key NextDNS refused). */
    private val target: AccountId? = accounts.activeId().takeIf { purpose == ProviderLoginPurpose.SignInAgain }

    /** The account the verified key was stored in; the profile step works on it. */
    private var signedInAccount: AccountId? = null
    private var committing = false

    val flowState = flow.state
    private val _results = MutableSharedFlow<ProviderLoginResult>(extraBufferCapacity = 1)
    val results = _results.asSharedFlow()

    var profiles by mutableStateOf(emptyList<NextDnsProfile>())
        private set

    var selectedProfile by mutableStateOf<NextDnsProfile?>(null)
        private set

    private val _state = MutableStateFlow(initialLoginState())
    val state = _state.asStateFlow()

    fun submit() {
        val current = _state.value
        if (current.submitting) return

        val validation = validate(current)
        if (validation.isNotEmpty()) {
            _state.value = current.copy(
                fieldErrors = validation,
                generalError = null,
            )
            return
        }
        if (admission(current) == AccountAdmission.LimitReached) {
            _state.value = current.copy(
                fieldErrors = emptyMap(),
                generalError = NextDnsLoginFailure.AccountLimitReached,
            )
            return
        }

        viewModelScope.launch {
            _state.value = current.copy(
                submitting = true,
                fieldErrors = emptyMap(),
                generalError = null,
            )

            when (
                val result = authRepository.login(
                    state = current,
                    activate = purpose.activatesOnSignIn,
                    target = target,
                )
            ) {
                NextDnsLoginOutcome.RequiresTwoFactor -> {
                    _state.update {
                        it.copy(
                            requiresTwoFactor = true,
                            code = "",
                            submitting = false,
                        )
                    }
                }

                is NextDnsLoginOutcome.Authenticated -> {
                    signedInAccount = result.accountId
                    profiles = result.profiles
                    clearSecrets()
                    val remembered = accounts.accounts.value.firstOrNull { it.id == result.accountId }?.profileId
                    flow.authenticated(remembered, result.profiles.map { it.id })
                        ?.let { id -> result.profiles.firstOrNull { it.id == id } }
                        ?.let { profile ->
                            selectedProfile = profile
                            commitSelectedProfile()
                        }
                }

                is NextDnsLoginOutcome.Failure -> {
                    _state.update { state ->
                        val fieldErrors = result.fieldErrors(state.mode)
                        state.copy(
                            submitting = false,
                            fieldErrors = fieldErrors,
                            generalError = result.reason.takeIf { fieldErrors.isEmpty() },
                        )
                    }
                }
            }
        }
    }

    internal fun validate(
        state: NextDnsLoginUiState,
    ): Map<NextDnsLoginField, NextDnsLoginFailure> = buildMap {
        when (state.mode) {
            NextDnsLoginMode.Password -> {
                when {
                    state.email.isBlank() -> put(
                        NextDnsLoginField.Email,
                        NextDnsLoginFailure.Required,
                    )

                    !Patterns.EMAIL_ADDRESS.matcher(state.email.trim()).matches() -> put(
                        NextDnsLoginField.Email,
                        NextDnsLoginFailure.InvalidEmail,
                    )
                }
                if (state.password.isBlank()) {
                    put(NextDnsLoginField.Password, NextDnsLoginFailure.Required)
                }
                if (
                    state.requiresTwoFactor &&
                    !isValidTwoFactorCode(state.code)
                ) {
                    put(
                        NextDnsLoginField.Code,
                        if (state.code.isBlank()) {
                            NextDnsLoginFailure.Required
                        } else {
                            NextDnsLoginFailure.InvalidTwoFactorFormat
                        }
                    )
                }
            }

            NextDnsLoginMode.ApiKey -> {
                if (state.apiKey.isBlank()) {
                    put(NextDnsLoginField.ApiKey, NextDnsLoginFailure.Required)
                }
            }
        }
    }

    fun setMode(mode: NextDnsLoginMode) {
        if (_state.value.submitting || _state.value.mode == mode) return
        authRepository.discardPendingKey()
        _state.update {
            it.copy(
                mode = mode,
                requiresTwoFactor = false,
                code = "",
                fieldErrors = emptyMap(),
                generalError = null,
            )
        }
    }

    fun onEmailChanged(value: String) {
        authRepository.discardPendingKey()
        updateField(NextDnsLoginField.Email) { copy(email = value) }
    }

    fun onPasswordChanged(value: String) {
        authRepository.discardPendingKey()
        updateField(NextDnsLoginField.Password) { copy(password = value) }
    }

    fun onCodeChanged(value: String) {
        updateField(NextDnsLoginField.Code) {
            copy(code = value.filter(Char::isDigit).take(6))
        }
    }

    fun onApiKeyChanged(value: String) {
        updateField(NextDnsLoginField.ApiKey) { copy(apiKey = value) }
    }

    private fun updateField(
        field: NextDnsLoginField,
        update: NextDnsLoginUiState.() -> NextDnsLoginUiState,
    ) {
        if (_state.value.submitting) return
        _state.update { current ->
            val fieldsToClear = if (
                field == NextDnsLoginField.Email || field == NextDnsLoginField.Password
            ) {
                setOf(NextDnsLoginField.Email, NextDnsLoginField.Password)
            } else {
                setOf(field)
            }
            current.update().copy(
                fieldErrors = current.fieldErrors - fieldsToClear,
                generalError = null,
            )
        }
    }

    fun setProfile(profile: NextDnsProfile) {
        selectedProfile = profile
        flow.profileSelected(profile.id)
        if (!purpose.showsSuccessStep) commitSelectedProfile()
    }

    fun resumeSession() {
        if (
            resumeRequested ||
            sessionManager.state.value != NextDnsManagementSession.Active ||
            flow.state.value.step != ProviderLoginStep.Login
        ) {
            return
        }
        resumeRequested = true
        signedInAccount = accounts.activeId()
        viewModelScope.launch {
            when (val result = profileRepository.profiles()) {
                is ApiResult.Success -> {
                    profiles = result.value
                    flow.authenticated()
                }

                else -> resumeRequested = false
            }
        }
    }

    fun back() {
        flow.back()
    }

    fun cancel() {
        _results.tryEmit(ProviderLoginResult.Cancelled)
    }

    /**
     * Finishes the sign-in with [selectedProfile]. Set-up applies it to this phone (ADNS's flow; the account is
     * already active). Adding an account or signing in again only remembers it for the account, and adding then
     * makes the account active; Private DNS stays as it is (owner decision A3).
     */
    fun commitSelectedProfile() {
        val profile = selectedProfile ?: return
        val account = signedInAccount ?: return
        if (committing) return
        committing = true
        viewModelScope.launch {
            val completed = if (purpose.writesPrivateDns) {
                profileRepository.selectProfile(profile) is DnsConfigurationResult.Changed
            } else {
                accounts.setProfile(account, profile.id, profile.name)
                purpose != ProviderLoginPurpose.AddAccount || accounts.activate(account)
            }
            committing = false
            if (completed) {
                _results.emit(
                    ProviderLoginResult.Completed(
                        providerId = DnsProviderCatalog.NEXTDNS.value,
                        profileId = profile.id,
                    )
                )
            }
        }
    }

    /** Creates a profile on the account that just signed in, which (when adding an account) isn't active yet. */
    fun createProfile(name: String) {
        val account = signedInAccount ?: return
        val repository = NextDnsProfileRepository(
            context = getApplication(),
            api = { ApiClient.nextDnsApiFor(account) },
            accountId = account,
        )
        viewModelScope.launch {
            when (val result = repository.createProfile(name)) {
                is ApiResult.Success -> profiles = profiles + result.value
                else -> Unit
            }
        }
    }

    /** Whether this sign-in would be a 21st account, asked before the network (see `AccountRepository.admission`). */
    private fun admission(state: NextDnsLoginUiState): AccountAdmission = accounts.admission(
        service = DnsService.NEXTDNS,
        email = state.email.trim().takeIf { state.mode == NextDnsLoginMode.Password },
        credential = state.apiKey.trim()
            .takeIf { state.mode == NextDnsLoginMode.ApiKey && it.isNotEmpty() }
            ?.let(AccountCredential::NextDnsApiKey),
        target = target,
    )

    /**
     * Signing in again starts with the account's e-mail filled in (or on the API-key tab for an account added with
     * a key), so the user only types the password.
     */
    private fun initialLoginState(): NextDnsLoginUiState {
        if (purpose != ProviderLoginPurpose.SignInAgain) return NextDnsLoginUiState()
        val account = accounts.active.value ?: return NextDnsLoginUiState()
        return account.email?.let { NextDnsLoginUiState(email = it) }
            ?: NextDnsLoginUiState(mode = NextDnsLoginMode.ApiKey)
    }

    private fun clearSecrets() {
        _state.value = NextDnsLoginUiState()
        authRepository.discardPendingKey()
    }

    override fun onCleared() {
        clearSecrets()
        super.onCleared()
    }
}
