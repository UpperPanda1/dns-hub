package org.rafee_m.dnshub.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.activation.AndroidShizukuGateway
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.data.activation.ShizukuGateway
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.data.nextdns.profile.NextDnsProfileRepository
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.isNextDns
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.domain.account.DnsService

sealed interface PermissionAcquisitionState {
    data object Idle : PermissionAcquisitionState
    data object WaitingForAdb : PermissionAcquisitionState
    data object RequestingShizuku : PermissionAcquisitionState
    data object Granting : PermissionAcquisitionState
    data object Granted : PermissionAcquisitionState
    data object ShizukuUnavailable : PermissionAcquisitionState
    data object Denied : PermissionAcquisitionState

    /** Shizuku answered, but the permission isn't there. */
    data object Failed : PermissionAcquisitionState
}

class OnboardingViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    private val catalog = DnsProviderCatalog.default
    private val activationRepository = ActivationRepositories.getInstance(application)
    private val dnsRepository = DnsRepository(application)
    private val profileRepository = NextDnsProfileRepository(application)
    private val flow = OnboardingFlow(
        catalog = catalog,
        initialState = restoreState(savedStateHandle).let { restored ->
            if (
                restored == OnboardingFlowState() &&
                activationRepository.state.value.needsModeChoice &&
                dnsRepository.currentSelection().isNextDns()
            ) {
                OnboardingFlowState(
                    step = OnboardingStep.ActivationMode,
                    draft = OnboardingDraft(
                        providerSelection = dnsRepository.currentSelection(),
                        nextDnsProfileId = profileRepository.currentProfileId(),
                    ),
                )
            } else {
                restored
            }
        },
    )

    val state = flow.state
    private val _permissionState = MutableStateFlow<PermissionAcquisitionState>(
        PermissionAcquisitionState.Idle
    )
    val permissionState = _permissionState.asStateFlow()
    private val _completion = MutableSharedFlow<AfterOnboarding>(extraBufferCapacity = 1)
    val completion = _completion.asSharedFlow()

    private var permissionCheckJob: Job? = null
    private val shizuku: ShizukuGateway = AndroidShizukuGateway(application)
    private var shizukuJob: Job? = null

    fun dispatch(intent: OnboardingIntent) {
        if (intent == OnboardingIntent.Back) stopPermissionCheck()
        flow.dispatch(intent)
        persistState()
    }

    fun selectNextDnsProfile(profile: NextDnsProfile) {
        dispatch(OnboardingIntent.ProviderLoginCompleted(profile.id))
    }

    /** The AdGuard sign-in came back with a stored account. */
    fun adGuardSignedIn() = dispatch(OnboardingIntent.AdGuardSignInCompleted)

    /**
     * Goes on with an AdGuard account that is already signed in (the user went back, or set-up was interrupted), as the
     * NextDNS set-up does. False when there is none: the sign-in has to open.
     */
    fun resumeAdGuardAccount(): Boolean {
        val account = AccountRepositories.getInstance(getApplication()).active.value
        val ready = account?.service == DnsService.ADGUARD && account.signedIn && account.profileId != null
        if (ready) adGuardSignedIn()
        return ready
    }

    fun startPermissionCheck() {
        if (permissionCheckJob?.isActive == true) return
        _permissionState.value = PermissionAcquisitionState.WaitingForAdb
        permissionCheckJob = viewModelScope.launch {
            while (!permissionGranted()) delay(PERMISSION_POLL_INTERVAL_MS)
            onPermissionGranted()
        }
    }

    /** Asks Android, and tells every screen that shows the state. */
    private fun permissionGranted(): Boolean {
        activationRepository.refreshPermission()
        return activationRepository.state.value.permission == PermissionState.Granted
    }

    private fun onPermissionGranted() {
        _permissionState.value = PermissionAcquisitionState.Granted
        flow.dispatch(OnboardingIntent.ActivationGranted)
        persistState()
    }

    fun stopPermissionCheck() {
        permissionCheckJob?.cancel()
        permissionCheckJob = null
        if (_permissionState.value == PermissionAcquisitionState.WaitingForAdb) {
            _permissionState.value = PermissionAcquisitionState.Idle
        }
    }

    /** The user left the page. Whatever was going on ends, and the next visit starts from the beginning. */
    fun stopPermissionAcquisition() {
        stopPermissionCheck()
        shizukuJob?.cancel()
        _permissionState.value = PermissionAcquisitionState.Idle
    }

    /** Gets the permission through Shizuku ([shizukuActivation]); also "Retry". */
    fun requestShizukuActivation() {
        val previous = shizukuJob
        shizukuJob = viewModelScope.launch {
            // Two at once would share one helper process, and the first to end would end it for both.
            previous?.cancelAndJoin()
            shizukuActivation(shizuku, ::permissionGranted).collect { state ->
                if (state == PermissionAcquisitionState.Granted) onPermissionGranted() else _permissionState.value = state
            }
        }
    }

    fun finish() {
        val draft = state.value.draft
        val mode = draft.mode ?: return
        val dns = draft.dnsToSave() ?: return
        if (
            mode == org.rafee_m.dnshub.data.activation.ActivationMode.PrivilegedDnsControl &&
            activationRepository.state.value.permission != PermissionState.Granted
        ) {
            return
        }
        viewModelScope.launch {
            when (dns) {
                is OnboardingDns.NextDnsProfile -> profileRepository.selectProfileId(dns.profileId)
                is OnboardingDns.Provider -> dnsRepository.stageSelection(dns.selection)
                OnboardingDns.LeaveAsIs -> Unit
            }
            activationRepository.completeOnboarding(mode)
            clearSavedState()
            _completion.emit(draft.afterOnboarding())
        }
    }

    private fun persistState() {
        OnboardingStateCodec.encode(state.value).forEach { (key, value) ->
            savedStateHandle[key] = value
        }
    }

    private fun clearSavedState() {
        OnboardingStateCodec.encode(OnboardingFlowState()).keys.forEach { key ->
            savedStateHandle.remove<String>(key)
        }
    }

    override fun onCleared() {
        stopPermissionAcquisition()
        super.onCleared()
    }

    companion object {
        private const val PERMISSION_POLL_INTERVAL_MS = 1_000L

        private fun restoreState(handle: SavedStateHandle): OnboardingFlowState {
            val keys = OnboardingStateCodec.encode(OnboardingFlowState()).keys
            val values = keys.associateWith { key -> handle.get<String>(key) }
            return OnboardingStateCodec.decode(values)
        }
    }
}
