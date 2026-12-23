package org.rafee_m.dnshub.viewmodel

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.EnhancedProviderDefinition
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OnboardingStep {
    Welcome,
    Provider,
    Preset,
    ProviderLogin,
    ActivationMode,
    ActivationMethod,
    Adb,
    Shizuku,
    Success,
}

enum class PrivilegedMethod {
    Adb,
    Shizuku,
}

data class OnboardingDraft(
    val providerSelection: DnsProviderSelection? = null,
    val mode: ActivationMode? = null,
    val privilegedMethod: PrivilegedMethod? = null,
    val nextDnsProfileId: String? = null,
    /**
     * The user signed in to an AdGuard DNS account. No [providerSelection] goes with it: which AdGuard device this phone
     * uses is chosen on the device's own page afterwards (Slice 7c, P2).
     */
    val adGuardAccount: Boolean = false,
)

/** What finishing the set-up saves as this phone's Private DNS. */
sealed interface OnboardingDns {
    data class NextDnsProfile(val profileId: String) : OnboardingDns
    data class Provider(val selection: DnsProviderSelection) : OnboardingDns

    /** An AdGuard account: its device is chosen on the devices page, never guessed here (Slice 7c, P2). */
    data object LeaveAsIs : OnboardingDns
}

/** `null` while the set-up isn't complete (nothing may be finished then). */
fun OnboardingDraft.dnsToSave(): OnboardingDns? = when (providerSelection) {
    is DnsProviderSelection.Enhanced -> nextDnsProfileId?.let(OnboardingDns::NextDnsProfile)
    is DnsProviderSelection.Standard,
    is DnsProviderSelection.Custom,
    -> OnboardingDns.Provider(providerSelection)
    null -> OnboardingDns.LeaveAsIs.takeIf { adGuardAccount }
}

/** Where the app opens after the set-up. */
enum class AfterOnboarding {
    /** The app's normal first tab. */
    Home,

    /** Settings → Devices, where "Use on this phone" and "Add device" are. */
    AdGuardDevices,
}

/**
 * With an AdGuard account and the permission, one choice is left: the device this phone uses. Without the permission
 * there is nothing to put on the phone, so the app simply opens.
 */
fun OnboardingDraft.afterOnboarding(): AfterOnboarding =
    if (adGuardAccount && mode == ActivationMode.PrivilegedDnsControl) {
        AfterOnboarding.AdGuardDevices
    } else {
        AfterOnboarding.Home
    }

data class OnboardingFlowState(
    val step: OnboardingStep = OnboardingStep.Welcome,
    val draft: OnboardingDraft = OnboardingDraft(),
) {
    val dashboardOnlyEligible: Boolean
        get() = draft.adGuardAccount ||
            (draft.providerSelection is DnsProviderSelection.Enhanced && draft.nextDnsProfileId != null)
}

sealed interface OnboardingIntent {
    data object Continue : OnboardingIntent
    data class ProviderSelected(val selection: DnsProviderSelection) : OnboardingIntent
    data class PresetSelected(val selection: DnsProviderSelection.Standard) : OnboardingIntent
    data class ProviderLoginCompleted(val profileId: String) : OnboardingIntent
    /** The AdGuard sign-in stored an account and its server. */
    data object AdGuardSignInCompleted : OnboardingIntent
    data class ModeSelected(val mode: ActivationMode) : OnboardingIntent
    data class ActivationMethodSelected(val method: PrivilegedMethod) : OnboardingIntent
    data object ActivationGranted : OnboardingIntent
    data object Back : OnboardingIntent
}

class OnboardingFlow(
    private val catalog: DnsProviderCatalog,
    initialState: OnboardingFlowState = OnboardingFlowState(),
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<OnboardingFlowState> = _state.asStateFlow()

    fun dispatch(intent: OnboardingIntent) {
        when (intent) {
            OnboardingIntent.Continue -> continueFromWelcome()
            is OnboardingIntent.ProviderSelected -> selectProvider(intent.selection)
            is OnboardingIntent.PresetSelected -> selectPreset(intent.selection)
            is OnboardingIntent.ProviderLoginCompleted -> completeProviderLogin(intent.profileId)
            OnboardingIntent.AdGuardSignInCompleted -> completeAdGuardSignIn()
            is OnboardingIntent.ModeSelected -> selectMode(intent.mode)
            is OnboardingIntent.ActivationMethodSelected -> selectActivationMethod(intent.method)
            OnboardingIntent.ActivationGranted -> activationGranted()
            OnboardingIntent.Back -> goBack()
        }
    }

    private fun continueFromWelcome() {
        if (_state.value.step == OnboardingStep.Welcome) {
            _state.value = _state.value.copy(step = OnboardingStep.Provider)
        }
    }

    private fun selectProvider(selection: DnsProviderSelection) {
        if (_state.value.step != OnboardingStep.Provider) return
        when (selection) {
            is DnsProviderSelection.Enhanced -> {
                val provider = catalog.provider(selection) as? EnhancedProviderDefinition ?: return
                // An unlisted account provider (the AdGuard device) is used from its own page, never here.
                if (!provider.listed) return
                _state.value = OnboardingFlowState(
                    step = OnboardingStep.ProviderLogin,
                    draft = OnboardingDraft(providerSelection = selection),
                )
            }

            is DnsProviderSelection.Standard -> {
                val provider = catalog.standardProvider(selection.providerId) ?: return
                if (provider.presets.none { it.id == selection.presetId }) return
                _state.value = OnboardingFlowState(
                    step = if (provider.presets.size > 1) {
                        OnboardingStep.Preset
                    } else {
                        OnboardingStep.ActivationMethod
                    },
                    draft = OnboardingDraft(
                        providerSelection = selection,
                        mode = ActivationMode.PrivilegedDnsControl,
                    ),
                )
            }

            is DnsProviderSelection.Custom -> {
                val hostname = PrivateDnsHostname.parse(selection.hostname)?.ascii ?: return
                _state.value = OnboardingFlowState(
                    step = OnboardingStep.ActivationMethod,
                    draft = OnboardingDraft(
                        providerSelection = DnsProviderSelection.Custom(hostname),
                        mode = ActivationMode.PrivilegedDnsControl,
                    ),
                )
            }
        }
    }

    private fun selectPreset(selection: DnsProviderSelection.Standard) {
        if (_state.value.step != OnboardingStep.Preset) return
        val draftSelection = _state.value.draft.providerSelection
            as? DnsProviderSelection.Standard
            ?: return
        if (draftSelection.providerId != selection.providerId) return
        val provider = catalog.standardProvider(selection.providerId) ?: return
        if (provider.presets.none { it.id == selection.presetId }) return
        _state.value = _state.value.copy(
            step = OnboardingStep.ActivationMethod,
            draft = _state.value.draft.copy(providerSelection = selection),
        )
    }

    private fun completeProviderLogin(profileId: String) {
        if (
            _state.value.step != OnboardingStep.ProviderLogin ||
            _state.value.draft.providerSelection !is DnsProviderSelection.Enhanced ||
            profileId.isBlank()
        ) {
            return
        }
        _state.value = _state.value.copy(
            step = OnboardingStep.ActivationMode,
            draft = _state.value.draft.copy(nextDnsProfileId = profileId),
        )
    }

    private fun completeAdGuardSignIn() {
        if (_state.value.step != OnboardingStep.Provider) return
        _state.value = OnboardingFlowState(
            step = OnboardingStep.ActivationMode,
            draft = OnboardingDraft(adGuardAccount = true),
        )
    }

    private fun selectMode(mode: ActivationMode) {
        if (_state.value.step != OnboardingStep.ActivationMode) return
        if (mode == ActivationMode.DashboardOnly && !_state.value.dashboardOnlyEligible) return
        _state.value = _state.value.copy(
            step = if (mode == ActivationMode.DashboardOnly) {
                OnboardingStep.Success
            } else {
                OnboardingStep.ActivationMethod
            },
            draft = _state.value.draft.copy(mode = mode),
        )
    }

    private fun selectActivationMethod(method: PrivilegedMethod) {
        if (
            _state.value.step != OnboardingStep.ActivationMethod ||
            _state.value.draft.mode != ActivationMode.PrivilegedDnsControl
        ) {
            return
        }
        _state.value = _state.value.copy(
            step = when (method) {
                PrivilegedMethod.Adb -> OnboardingStep.Adb
                PrivilegedMethod.Shizuku -> OnboardingStep.Shizuku
            },
            draft = _state.value.draft.copy(privilegedMethod = method),
        )
    }

    private fun activationGranted() {
        if (
            _state.value.step == OnboardingStep.Adb ||
            _state.value.step == OnboardingStep.Shizuku
        ) {
            _state.value = _state.value.copy(step = OnboardingStep.Success)
        }
    }

    private fun goBack() {
        val current = _state.value
        val previous = when (current.step) {
            OnboardingStep.Welcome -> OnboardingStep.Welcome
            OnboardingStep.Provider -> OnboardingStep.Welcome
            OnboardingStep.Preset -> OnboardingStep.Provider
            OnboardingStep.ProviderLogin -> OnboardingStep.Provider
            // The AdGuard sign-in is its own activity, not a step: back goes to the list it was opened from.
            OnboardingStep.ActivationMode ->
                if (current.draft.adGuardAccount) OnboardingStep.Provider else OnboardingStep.ProviderLogin
            OnboardingStep.ActivationMethod -> previousBeforeActivation(current.draft)
            OnboardingStep.Adb,
            OnboardingStep.Shizuku,
            -> OnboardingStep.ActivationMethod

            OnboardingStep.Success -> if (
                current.draft.mode == ActivationMode.DashboardOnly
            ) {
                OnboardingStep.ActivationMode
            } else {
                OnboardingStep.ActivationMethod
            }
        }
        _state.value = current.copy(step = previous)
    }

    private fun previousBeforeActivation(draft: OnboardingDraft): OnboardingStep {
        if (draft.adGuardAccount || draft.providerSelection is DnsProviderSelection.Enhanced) {
            return OnboardingStep.ActivationMode
        }
        val standard = draft.providerSelection as? DnsProviderSelection.Standard
        val hasPresetChoice = standard
            ?.let { catalog.standardProvider(it.providerId) }
            ?.presets
            ?.size
            ?.let { it > 1 }
            ?: false
        return if (hasPresetChoice) OnboardingStep.Preset else OnboardingStep.Provider
    }
}
