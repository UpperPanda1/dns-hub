package org.rafee_m.dnshub.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ProviderLoginStep {
    Login,
    Profile,
    Success,
}

data class ProviderLoginFlowState(
    val step: ProviderLoginStep = ProviderLoginStep.Login,
    val selectedProfileId: String? = null,
)

/**
 * Why the NextDNS sign-in was opened; decides what finishing it does (several-accounts design, "Sign-in purposes").
 * [storageValue] travels in the activity's intent extra.
 */
enum class ProviderLoginPurpose(val storageValue: String) {
    /** Change Provider → NextDNS, or onboarding: ADNS's flow; finishing applies the profile to this phone. */
    SetUp("set_up"),

    /** Change Account → Add account: a further account; it becomes active when saved, Private DNS stays as it is. */
    AddAccount("add_account"),

    /** The active account's key was refused: a new key for it; Private DNS stays as it is. */
    SignInAgain("sign_in_again"),
    ;

    /** The account becomes active as soon as the key is verified (else only when the profile is chosen). */
    val activatesOnSignIn: Boolean get() = this != AddAccount

    /** Only setting NextDNS up writes Private DNS; accounts never do (owner decision A3). */
    val writesPrivateDns: Boolean get() = this == SetUp

    /** The "Your DNS settings have been updated" screen fits only when they were. */
    val showsSuccessStep: Boolean get() = this == SetUp

    companion object {
        /** The intent extra that carries [storageValue] to `ProviderLoginActivity`. */
        const val EXTRA = "provider_login_purpose"

        /** A missing or unknown value (an old intent, a typo) is the original behaviour, [SetUp]. */
        fun fromStorage(value: String?): ProviderLoginPurpose =
            entries.firstOrNull { it.storageValue == value } ?: SetUp
    }
}

class ProviderLoginFlow(private val purpose: ProviderLoginPurpose = ProviderLoginPurpose.SetUp) {
    private val _state = MutableStateFlow(ProviderLoginFlowState())
    val state: StateFlow<ProviderLoginFlowState> = _state.asStateFlow()

    /**
     * The key was verified; shows the profile step. When signing in again and the account's remembered profile is
     * still among [profileIds], returns it: the caller completes at once, nothing to choose.
     */
    fun authenticated(rememberedProfileId: String? = null, profileIds: List<String> = emptyList()): String? {
        _state.value = ProviderLoginFlowState(step = ProviderLoginStep.Profile)
        return rememberedProfileId?.takeIf {
            purpose == ProviderLoginPurpose.SignInAgain && it in profileIds
        }
    }

    /** Without a success step the profile step stays visible while the caller saves the choice. */
    fun profileSelected(profileId: String) {
        _state.value = ProviderLoginFlowState(
            step = if (purpose.showsSuccessStep) ProviderLoginStep.Success else ProviderLoginStep.Profile,
            selectedProfileId = profileId,
        )
    }

    fun back() {
        _state.value = when (_state.value.step) {
            ProviderLoginStep.Login -> _state.value
            ProviderLoginStep.Profile -> ProviderLoginFlowState(ProviderLoginStep.Login)
            ProviderLoginStep.Success -> _state.value.copy(step = ProviderLoginStep.Profile)
        }
    }
}

sealed interface ProviderLoginResult {
    data class Completed(
        val providerId: String,
        val profileId: String,
    ) : ProviderLoginResult

    data object Cancelled : ProviderLoginResult
}
