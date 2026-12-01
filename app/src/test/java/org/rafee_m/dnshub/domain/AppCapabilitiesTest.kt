package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderId
import org.rafee_m.dnshub.data.provider.ResolverPresetId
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
                provider = standardProvider,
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
                provider = standardProvider,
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
                    mode = ActivationMode.NextDnsControlOnly,
                    permission = PermissionState.Missing,
                ),
                provider = DnsProviderSelection.Enhanced(ProviderId("nextdns")),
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
        provider: DnsProviderSelection = standardProvider,
        service: DnsService?,
        session: Boolean,
        profile: Boolean,
    ) = AppCapabilityInputs(
        activation = ActivationState(
            onboardingComplete = true,
            mode = mode,
            permission = if (mode == ActivationMode.PrivilegedDnsControl) PermissionState.Granted else PermissionState.Missing,
        ),
        provider = provider,
        nextDnsSessionActive = session,
        nextDnsProfileSelected = profile,
        activeService = service,
    )

    @Test
    fun `stats and logs follow the active account whatever the provider`() {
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
    fun `dashboard-only stays available with the NextDNS provider and no account`() {
        val capabilities = deriveAppCapabilities(
            inputs(mode = ActivationMode.NextDnsControlOnly, provider = nextDnsProvider, service = null, session = false, profile = false),
        )

        assertEquals(AppDestination.Main(MainTab.Settings), capabilities.startupDestination)
    }

    @Test
    fun `dashboard-only with another provider is fine once an account is active`() {
        val capabilities = deriveAppCapabilities(
            inputs(mode = ActivationMode.NextDnsControlOnly, service = DnsService.NEXTDNS, session = true, profile = true),
        )

        assertEquals(AppDestination.Main(MainTab.Settings), capabilities.startupDestination)
        assertFalse(capabilities.showActivationWarning)
    }

    @Test
    fun `dashboard-only with another provider and no account still asks to activate`() {
        val capabilities = deriveAppCapabilities(
            inputs(mode = ActivationMode.NextDnsControlOnly, service = null, session = false, profile = false),
        )

        assertEquals(AppDestination.Activation, capabilities.startupDestination)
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
                provider = standardProvider,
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
                    mode = ActivationMode.NextDnsControlOnly,
                    permission = PermissionState.Missing,
                ),
                provider = DnsProviderSelection.Enhanced(ProviderId("nextdns")),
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

    private companion object {
        val standardProvider = DnsProviderSelection.Standard(
            ProviderId("adguard"),
            ResolverPresetId("default"),
        )
        val nextDnsProvider = DnsProviderSelection.Enhanced(ProviderId("nextdns"))
    }
}
