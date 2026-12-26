package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.domain.account.DnsService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCapabilitiesTest {
    @Test
    fun `privileged mode exposes dns controls and home`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl,
                    permission = PermissionState.Granted,
                ),
                nextDnsSessionActive = false,
                nextDnsProfileSelected = false,
            )
        )

        assertTrue(capabilities.canControlPrivateDns)
        assertTrue(capabilities.canUseDnsToggleSurfaces)
        assertTrue(capabilities.showHome)
        assertFalse(capabilities.showStats)
        assertFalse(capabilities.showLogs)
        assertEquals(MainTab.Home, capabilities.defaultTab)
        assertEquals(AppDestination.Main(MainTab.Home), capabilities.startupDestination)
    }

    @Test
    fun `permission loss keeps privileged intent and routes to activation`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl,
                    permission = PermissionState.Missing,
                ),
                nextDnsSessionActive = false,
                nextDnsProfileSelected = false,
            )
        )

        assertFalse(capabilities.canControlPrivateDns)
        assertTrue(capabilities.showHome)
        assertTrue(capabilities.showActivationWarning)
        assertEquals(AppDestination.Activation, capabilities.startupDestination)
    }

    @Test
    fun `nextdns control-only hides home and defaults to settings`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.DashboardOnly,
                    permission = PermissionState.Missing,
                ),
                nextDnsSessionActive = true,
                nextDnsProfileSelected = true,
            )
        )

        assertFalse(capabilities.canControlPrivateDns)
        assertFalse(capabilities.canUseDnsToggleSurfaces)
        assertFalse(capabilities.showHome)
        assertTrue(capabilities.showStats)
        assertTrue(capabilities.showLogs)
        assertTrue(capabilities.canManageNextDns)
        assertEquals(MainTab.Settings, capabilities.defaultTab)
        assertEquals(
            listOf(MainTab.Settings, MainTab.Stats, MainTab.Logs),
            capabilities.visibleTabs,
        )
        assertEquals(AppDestination.Main(MainTab.Settings), capabilities.startupDestination)
    }

    // --- Slice 5: dashboards follow the active account, not the phone's Private DNS provider ---

    private fun inputs(
        mode: ActivationMode = ActivationMode.PrivilegedDnsControl,
        service: DnsService?,
        session: Boolean,
        profile: Boolean,
    ) = AppCapabilityInputs(
        activation = ActivationState(
            onboardingComplete = true,
            mode = mode,
            permission = if (mode == ActivationMode.PrivilegedDnsControl) PermissionState.Granted else PermissionState.Missing,
        ),
        nextDnsSessionActive = session,
        nextDnsProfileSelected = profile,
        activeService = service,
    )

    @Test
    fun `stats and logs follow the active account`() {
        val capabilities = deriveAppCapabilities(inputs(service = DnsService.NEXTDNS, session = true, profile = true))

        assertTrue(capabilities.canManageNextDns)
        assertTrue(capabilities.showStats)
        assertTrue(capabilities.showLogs)
        assertTrue(capabilities.showNextDnsSettings)
    }

    @Test
    fun `an adguard account never shows nextdns dashboards`() {
        val capabilities = deriveAppCapabilities(inputs(service = DnsService.ADGUARD, session = false, profile = false))

        assertFalse(capabilities.canManageNextDns)
        assertFalse(capabilities.showStats)
        assertFalse(capabilities.showNextDnsSettings)
    }

    @Test
    fun `nextdns settings show for a signed-out nextdns account`() {
        val capabilities = deriveAppCapabilities(inputs(service = DnsService.NEXTDNS, session = false, profile = true))

        assertTrue(capabilities.showNextDnsSettings)
        assertFalse(capabilities.canManageNextDns)
    }

    @Test
    fun `dashboard-only opens on Settings with an active account`() {
        val capabilities = deriveAppCapabilities(
            inputs(mode = ActivationMode.DashboardOnly, service = DnsService.NEXTDNS, session = true, profile = true),
        )

        assertEquals(AppDestination.Main(MainTab.Settings), capabilities.startupDestination)
        assertFalse(capabilities.showActivationWarning)
    }

    @Test
    fun `dashboard-only without any account opens Settings, where an account can be added`() {
        // Until 2026-12-23 this forced the Activation screen, which has no way out without an account or the
        // permission: signing out of the last AdGuard account locked the user out of the app (Slice 7c).
        val capabilities = deriveAppCapabilities(
            inputs(mode = ActivationMode.DashboardOnly, service = null, session = false, profile = false),
        )

        assertEquals(AppDestination.Main(MainTab.Settings), capabilities.startupDestination)
        assertFalse(capabilities.showActivationWarning)
    }

    @Test
    fun `a missing permission still asks to activate outside dashboard-only mode`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(true, ActivationMode.PrivilegedDnsControl, PermissionState.Missing),
                nextDnsSessionActive = false,
                nextDnsProfileSelected = false,
                activeService = DnsService.ADGUARD,
            ),
        )

        assertEquals(AppDestination.Activation, capabilities.startupDestination)
        assertTrue("and an AdGuard account offers the way out", capabilities.canUseDashboardOnly)
    }

    @Test
    fun `unfinished onboarding always routes to onboarding`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(
                    onboardingComplete = false,
                    mode = null,
                    permission = PermissionState.Missing,
                ),
                nextDnsSessionActive = false,
                nextDnsProfileSelected = false,
            )
        )

        assertEquals(AppDestination.Onboarding, capabilities.startupDestination)
    }

    @Test
    fun `unavailable current tab falls back to capability default`() {
        val capabilities = deriveAppCapabilities(
            AppCapabilityInputs(
                activation = ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.DashboardOnly,
                    permission = PermissionState.Missing,
                ),
                nextDnsSessionActive = true,
                nextDnsProfileSelected = true,
            )
        )

        assertEquals(
            MainTab.Settings,
            resolveAvailableMainTab(MainTab.Home, capabilities),
        )
        assertEquals(
            MainTab.Stats,
            resolveAvailableMainTab(MainTab.Stats, capabilities),
        )
    }

    // --- AdGuard's Stats and Logs tabs (Slices 9a, 10.1) ---

    private fun adGuardInputs(
        mode: ActivationMode = ActivationMode.PrivilegedDnsControl,
        server: Boolean = true,
        signedIn: Boolean = true,
    ) = inputs(mode = mode, service = DnsService.ADGUARD, session = false, profile = false)
        .copy(adGuardServerSelected = server && signedIn, adGuardSignedIn = signedIn)

    @Test
    fun `an adguard account with a server has Stats and Logs, in both modes`() {
        val privileged = deriveAppCapabilities(adGuardInputs())
        assertEquals(listOf(MainTab.Home, MainTab.Stats, MainTab.Logs, MainTab.Settings), privileged.visibleTabs)
        assertEquals(DnsService.ADGUARD, privileged.logsService)
        assertEquals(DnsService.ADGUARD, privileged.statsService)
        assertTrue(privileged.showLogs)

        val dashboardOnly = deriveAppCapabilities(adGuardInputs(mode = ActivationMode.DashboardOnly))
        assertEquals(listOf(MainTab.Home, MainTab.Stats, MainTab.Logs, MainTab.Settings), dashboardOnly.visibleTabs)
    }

    // --- Home in dashboard-only mode (plan 2026-12-24-adguard-home, H1) ---

    @Test
    fun `dashboard-only with AdGuard opens on Home, without the phone's part`() {
        listOf(true, false).forEach { server ->
            val capabilities = deriveAppCapabilities(adGuardInputs(mode = ActivationMode.DashboardOnly, server = server))
            assertTrue(capabilities.showHome)
            assertFalse("the app doesn't manage Private DNS here", capabilities.homeShowsPhone)
            assertEquals(MainTab.Home, capabilities.defaultTab)
            assertEquals(AppDestination.Main(MainTab.Home), capabilities.startupDestination)
            assertEquals(MainTab.Home, capabilities.visibleTabs.first())
        }
        assertTrue(deriveAppCapabilities(adGuardInputs()).homeShowsPhone)
    }

    @Test
    fun `dashboard-only with a signed-out AdGuard account opens on Settings, where it can sign in`() {
        val capabilities = deriveAppCapabilities(adGuardInputs(mode = ActivationMode.DashboardOnly, signedIn = false))
        assertFalse(capabilities.showHome)
        assertEquals(listOf(MainTab.Settings), capabilities.visibleTabs)
        assertEquals(MainTab.Settings, capabilities.defaultTab)
    }

    @Test
    fun `switching the account in Settings stays there, whatever the first tab becomes`() {
        val adGuard = deriveAppCapabilities(adGuardInputs(mode = ActivationMode.DashboardOnly))
        val nextDns = deriveAppCapabilities(
            inputs(mode = ActivationMode.DashboardOnly, service = DnsService.NEXTDNS, session = true, profile = true),
        )
        assertEquals(MainTab.Settings, resolveAvailableMainTab(MainTab.Settings, adGuard))
        assertEquals(MainTab.Settings, resolveAvailableMainTab(MainTab.Settings, nextDns))
        assertEquals("Home is gone with the account", MainTab.Settings, resolveAvailableMainTab(MainTab.Home, nextDns))
        // MainActivity starts the tab choice over when this changes, so it must not depend on the account.
        assertEquals(nextDns.homeShowsPhone, adGuard.homeShowsPhone)
    }

    @Test
    fun `without a server or a sign-in there is neither tab`() {
        val capabilities = deriveAppCapabilities(adGuardInputs(server = false))
        assertFalse(capabilities.showLogs)
        assertEquals(null, capabilities.logsService)
        assertFalse(capabilities.showStats)
        assertEquals(null, capabilities.statsService)
    }

    @Test
    fun `nextdns keeps its own tabs and their session check`() {
        val capabilities = deriveAppCapabilities(inputs(service = DnsService.NEXTDNS, session = true, profile = true))
        assertEquals(DnsService.NEXTDNS, capabilities.logsService)
        assertEquals(DnsService.NEXTDNS, capabilities.statsService)
        assertEquals(listOf(MainTab.Stats, MainTab.Logs), MainTab.entries.filter { needsNextDnsSession(it, capabilities) })
    }

    @Test
    fun `opening adguard's tabs never asks for a nextdns sign-in`() {
        val adGuard = deriveAppCapabilities(adGuardInputs())
        assertEquals(emptyList<MainTab>(), MainTab.entries.filter { needsNextDnsSession(it, adGuard) })
    }

    @Test
    fun `switching from nextdns to adguard stays on Stats and on Logs`() {
        val adGuard = deriveAppCapabilities(adGuardInputs())
        assertEquals(MainTab.Stats, resolveAvailableMainTab(MainTab.Stats, adGuard))
        assertEquals(MainTab.Logs, resolveAvailableMainTab(MainTab.Logs, adGuard))
    }

    @Test
    fun `Back from requests opened in Stats leads to Stats, else to the first tab`() {
        val privileged = deriveAppCapabilities(adGuardInputs())
        assertEquals(MainTab.Stats, backTab(openedFrom = MainTab.Stats, privileged))
        assertEquals(MainTab.Home, backTab(openedFrom = null, privileged))
        val dashboardOnly = deriveAppCapabilities(adGuardInputs(mode = ActivationMode.DashboardOnly))
        assertEquals("Home is there too since Slice 6.1", MainTab.Home, backTab(openedFrom = null, dashboardOnly))
        assertEquals("a device's page", MainTab.Settings, backTab(openedFrom = MainTab.Settings, dashboardOnly))
        // The account was signed out meanwhile: there is no Stats tab to go back to.
        assertEquals(MainTab.Home, backTab(openedFrom = MainTab.Stats, deriveAppCapabilities(adGuardInputs(server = false))))
    }
}
