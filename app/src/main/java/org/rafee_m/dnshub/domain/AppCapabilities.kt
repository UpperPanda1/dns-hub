package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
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
 * What the capability rule looks at: the permission and mode, and the **active account in the app**. What the phone's
 * Private DNS uses decides nothing here (Slice 5, owner, 2026-12-01; the last such rule went with Slice 7c).
 *
 * @param nextDnsSessionActive the active account is a NextDNS account with a working key.
 * @param nextDnsProfileSelected the active NextDNS account has a profile chosen to configure.
 * @param activeService the active account's service, or `null` when there is no account.
 * @param activeAccountReady the active account, of either service, is signed in and has a profile or server chosen.
 */
data class AppCapabilityInputs(
    val activation: ActivationState,
    val nextDnsSessionActive: Boolean,
    val nextDnsProfileSelected: Boolean,
    val activeService: DnsService? = null,
    val activeAccountReady: Boolean = false,
)

data class AppCapabilities(
    val canControlPrivateDns: Boolean,
    val canUseDnsToggleSurfaces: Boolean,
    val canManageNextDns: Boolean,
    /** Dashboard-only mode is offered: there is an account to manage, NextDNS or AdGuard (Slice 7c). */
    val canUseDashboardOnly: Boolean,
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
    // No provider check: what the phone uses doesn't decide what the app can configure (Slice 5, S1). An active
    // session already means the active account is a NextDNS account (AccountRepository.nextDnsSession).
    val canManageNextDns = inputs.nextDnsSessionActive && inputs.nextDnsProfileSelected
    val showHome = activation.onboardingComplete &&
        activation.mode == ActivationMode.PrivilegedDnsControl
    val showStats = canManageNextDns
    val showLogs = canManageNextDns
    val defaultTab = if (activation.mode == ActivationMode.DashboardOnly) {
        MainTab.Settings
    } else {
        MainTab.Home
    }
    val visibleTabs = if (activation.mode == ActivationMode.DashboardOnly) {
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
    // Never in dashboard-only mode, not even without an account: Settings can add one, and the Activation screen would
    // have no way out for a user without the permission.
    val requiresActivation = activation.needsReactivation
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
        canUseDashboardOnly = inputs.activeAccountReady,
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
