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
 * @param adGuardServerSelected the active account is an AdGuard one, signed in, with a server chosen to configure.
 * @param adGuardSignedIn the active account is an AdGuard one, signed in.
 */
data class AppCapabilityInputs(
    val activation: ActivationState,
    val nextDnsSessionActive: Boolean,
    val nextDnsProfileSelected: Boolean,
    val activeService: DnsService? = null,
    val adGuardServerSelected: Boolean = false,
    val adGuardSignedIn: Boolean = false,
)

data class AppCapabilities(
    val canControlPrivateDns: Boolean,
    val canUseDnsToggleSurfaces: Boolean,
    val canManageNextDns: Boolean,
    /**
     * Dashboard-only mode is offered: there is an account, NextDNS or AdGuard (Slice 7c). Also a signed-out one: this is
     * the way past the Activation screen, and Settings then offers the sign-in.
     */
    val canUseDashboardOnly: Boolean,
    /** "NextDNS settings" and its pages: the active account is a NextDNS one (signed in or not). */
    val showNextDnsSettings: Boolean,
    val showHome: Boolean,
    /**
     * Home has the switch for the phone's Private DNS; else it only shows the account (dashboard-only mode, H1). Depends on the
     * mode alone, never on the account.
     */
    val homeShowsPhone: Boolean,
    val showStats: Boolean,
    val showLogs: Boolean,
    /** Whose numbers the Stats tab shows; `null` without the tab (Slice 9a: AdGuard has one too). */
    val statsService: DnsService?,
    /** Whose log the Logs tab shows; `null` without the tab (Slice 10.1: AdGuard has one too). */
    val logsService: DnsService?,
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
    val homeShowsPhone = activation.onboardingComplete &&
        activation.mode == ActivationMode.PrivilegedDnsControl
    // Without the permission there is only the account's part, which only AdGuard accounts have (H1).
    val showHome = homeShowsPhone ||
        (activation.onboardingComplete && activation.mode == ActivationMode.DashboardOnly && inputs.adGuardSignedIn)
    // Both tabs show the active account's dashboard, so they come and go together.
    val dashboardService = when {
        canManageNextDns -> DnsService.NEXTDNS
        inputs.adGuardServerSelected -> DnsService.ADGUARD
        else -> null
    }
    val showStats = dashboardService != null
    val showLogs = dashboardService != null
    val settingsFirst = activation.mode == ActivationMode.DashboardOnly && !showHome
    val defaultTab = if (settingsFirst) {
        MainTab.Settings
    } else {
        MainTab.Home
    }
    val visibleTabs = if (settingsFirst) {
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
        canUseDashboardOnly = inputs.activeService != null,
        showNextDnsSettings = inputs.activeService == DnsService.NEXTDNS,
        showHome = showHome,
        homeShowsPhone = homeShowsPhone,
        showStats = showStats,
        showLogs = showLogs,
        statsService = dashboardService,
        logsService = dashboardService,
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

/** Where Back leads from a tab: to Stats when a number tapped there opened this one, else to the first tab. */
fun backTab(openedFromStats: Boolean, capabilities: AppCapabilities): MainTab =
    if (openedFromStats && MainTab.Stats in capabilities.visibleTabs) MainTab.Stats else capabilities.defaultTab

/**
 * Whether opening [tab] first needs a working NextDNS session (without one, the app asks to sign in again instead).
 * AdGuard's tabs don't: its own sign-in is watched by `AdGuardSessionViewModel`.
 */
fun needsNextDnsSession(tab: MainTab, capabilities: AppCapabilities): Boolean = when (tab) {
    MainTab.Stats -> capabilities.statsService != DnsService.ADGUARD
    MainTab.Logs -> capabilities.logsService != DnsService.ADGUARD
    MainTab.Home, MainTab.Settings -> false
}
