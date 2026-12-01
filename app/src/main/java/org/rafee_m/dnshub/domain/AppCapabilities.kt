package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.domain.account.DnsService

enum class MainTab {
    Home,
    Stats,
    Logs,
    Settings,
}

sealed interface AppDestination {
    data object Onboarding : AppDestination
    data object Activation : AppDestination
    data class Main(val tab: MainTab) : AppDestination
}

/**
 * What the capability rule looks at.
 *
 * Since Slice 5 (owner, 2026-12-01) the dashboards follow the **active account in the app**, not what the phone's
 * Private DNS uses: [provider] matters only for the Private DNS side (and the legacy dashboard-only check below).
 *
 * @param nextDnsSessionActive the active account is a NextDNS account with a working key.
 * @param nextDnsProfileSelected the active NextDNS account has a profile chosen to configure.
 * @param activeService the active account's service, or `null` when there is no account.
 */
data class AppCapabilityInputs(
    val activation: ActivationState,
    val provider: DnsProviderSelection,
    val nextDnsSessionActive: Boolean,
    val nextDnsProfileSelected: Boolean,
    val activeService: DnsService? = null,
)

data class AppCapabilities(
    val canControlPrivateDns: Boolean,
    val canUseDnsToggleSurfaces: Boolean,
    val canManageNextDns: Boolean,
    /** "NextDNS settings" and its pages: the active account is a NextDNS one (signed in or not). */
    val showNextDnsSettings: Boolean,
    val showHome: Boolean,
    val showStats: Boolean,
    val showLogs: Boolean,
    val showActivationWarning: Boolean,
    val canRunRuntimeMonitor: Boolean,
    val canUseWifiRules: Boolean,
    val defaultTab: MainTab,
    val visibleTabs: List<MainTab>,
    val startupDestination: AppDestination,
)

fun deriveAppCapabilities(inputs: AppCapabilityInputs): AppCapabilities {
    val activation = inputs.activation
    val isNextDns = (inputs.provider as? DnsProviderSelection.Enhanced)
        ?.providerId == DnsProviderCatalog.NEXTDNS
    // No provider check: what the phone uses doesn't decide what the app can configure (Slice 5, S1). An active
    // session already means the active account is a NextDNS account (AccountRepository.nextDnsSession).
    val canManageNextDns = inputs.nextDnsSessionActive && inputs.nextDnsProfileSelected
    // Dashboard-only mode needs something to show. Additive on purpose: the NextDNS provider is still enough, as
    // before, and an active account now is too, so nothing that worked before is sent to the Activation screen.
    val incompatibleControlOnlyProvider =
        activation.mode == ActivationMode.NextDnsControlOnly && !isNextDns && inputs.activeService == null
    val showHome = activation.onboardingComplete &&
        activation.mode == ActivationMode.PrivilegedDnsControl
    val showStats = canManageNextDns
    val showLogs = canManageNextDns
    val defaultTab = if (activation.mode == ActivationMode.NextDnsControlOnly) {
        MainTab.Settings
    } else {
        MainTab.Home
    }
    val visibleTabs = if (activation.mode == ActivationMode.NextDnsControlOnly) {
        buildList {
            add(MainTab.Settings)
            if (showStats) add(MainTab.Stats)
            if (showLogs) add(MainTab.Logs)
        }
    } else {
        buildList {
            if (showHome) add(MainTab.Home)
            if (showStats) add(MainTab.Stats)
            if (showLogs) add(MainTab.Logs)
            add(MainTab.Settings)
        }
    }
    val requiresActivation = activation.needsReactivation || incompatibleControlOnlyProvider
    val startupDestination = when {
        !activation.onboardingComplete -> AppDestination.Onboarding
        requiresActivation -> AppDestination.Activation
        else -> AppDestination.Main(
            defaultTab.takeIf(visibleTabs::contains) ?: MainTab.Settings
        )
    }

    return AppCapabilities(
        canControlPrivateDns = activation.canControlPrivateDns,
        canUseDnsToggleSurfaces = activation.canControlPrivateDns,
        canManageNextDns = canManageNextDns,
        showNextDnsSettings = inputs.activeService == DnsService.NEXTDNS,
        showHome = showHome,
        showStats = showStats,
        showLogs = showLogs,
        showActivationWarning = requiresActivation,
        canRunRuntimeMonitor = activation.canControlPrivateDns,
        canUseWifiRules = activation.canControlPrivateDns,
        defaultTab = defaultTab,
        visibleTabs = visibleTabs,
        startupDestination = startupDestination,
    )
}

fun resolveAvailableMainTab(
    current: MainTab,
    capabilities: AppCapabilities,
): MainTab = when {
    current in capabilities.visibleTabs -> current
    capabilities.defaultTab in capabilities.visibleTabs -> capabilities.defaultTab
    else -> MainTab.Settings
}
