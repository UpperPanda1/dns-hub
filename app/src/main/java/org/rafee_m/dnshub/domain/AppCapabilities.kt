package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection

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

data class AppCapabilityInputs(
    val activation: ActivationState,
    val provider: DnsProviderSelection,
    val nextDnsSessionActive: Boolean,
    val nextDnsProfileSelected: Boolean,
)

data class AppCapabilities(
    val canControlPrivateDns: Boolean,
    val canUseDnsToggleSurfaces: Boolean,
    val canManageNextDns: Boolean,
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
    val canManageNextDns = isNextDns &&
        inputs.nextDnsSessionActive &&
        inputs.nextDnsProfileSelected
    val incompatibleControlOnlyProvider =
        activation.mode == ActivationMode.NextDnsControlOnly && !isNextDns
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
