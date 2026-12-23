package org.rafee_m.dnshub.viewmodel

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderId
import org.rafee_m.dnshub.data.provider.ResolverPresetId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingFlowTest {
    @Test
    fun `standard provider with presets routes through preset and privileged activation`() {
        val flow = OnboardingFlow(DnsProviderCatalog.default)

        flow.dispatch(OnboardingIntent.Continue)
        assertEquals(OnboardingStep.Provider, flow.state.value.step)

        flow.dispatch(
            OnboardingIntent.ProviderSelected(
                DnsProviderSelection.Standard(
                    ProviderId("adguard"),
                    ResolverPresetId("default"),
                )
            )
        )
        assertEquals(OnboardingStep.Preset, flow.state.value.step)

        flow.dispatch(
            OnboardingIntent.PresetSelected(
                DnsProviderSelection.Standard(
                    ProviderId("adguard"),
                    ResolverPresetId("family"),
                )
            )
        )
        assertEquals(OnboardingStep.ActivationMethod, flow.state.value.step)
        assertEquals(
            ActivationMode.PrivilegedDnsControl,
            flow.state.value.draft.mode,
        )

        flow.dispatch(OnboardingIntent.ActivationMethodSelected(PrivilegedMethod.Adb))
        assertEquals(OnboardingStep.Adb, flow.state.value.step)
        flow.dispatch(OnboardingIntent.ActivationGranted)
        assertEquals(OnboardingStep.Success, flow.state.value.step)
    }

    @Test
    fun `single-preset and custom providers skip preset choice`() {
        val google = OnboardingFlow(DnsProviderCatalog.default).apply {
            dispatch(OnboardingIntent.Continue)
            dispatch(
                OnboardingIntent.ProviderSelected(
                    DnsProviderSelection.Standard(
                        ProviderId("google"),
                        ResolverPresetId("default"),
                    )
                )
            )
        }
        val custom = OnboardingFlow(DnsProviderCatalog.default).apply {
            dispatch(OnboardingIntent.Continue)
            dispatch(
                OnboardingIntent.ProviderSelected(
                    DnsProviderSelection.Custom("dns.example")
                )
            )
        }

        assertEquals(OnboardingStep.ActivationMethod, google.state.value.step)
        assertEquals(OnboardingStep.ActivationMethod, custom.state.value.step)
    }

    @Test
    fun `invalid custom hostname stays on provider choice`() {
        val flow = OnboardingFlow(DnsProviderCatalog.default)
        flow.dispatch(OnboardingIntent.Continue)

        flow.dispatch(
            OnboardingIntent.ProviderSelected(
                DnsProviderSelection.Custom("https://dns.example")
            )
        )

        assertEquals(OnboardingStep.Provider, flow.state.value.step)
    }

    @Test
    fun `nextdns offers control-only only after profile selection`() {
        val flow = OnboardingFlow(DnsProviderCatalog.default)
        flow.dispatch(OnboardingIntent.Continue)
        flow.dispatch(
            OnboardingIntent.ProviderSelected(
                DnsProviderSelection.Enhanced(ProviderId("nextdns"))
            )
        )

        assertEquals(OnboardingStep.ProviderLogin, flow.state.value.step)
        assertFalse(flow.state.value.dashboardOnlyEligible)

        flow.dispatch(OnboardingIntent.ProviderLoginCompleted("29a59d"))

        assertEquals(OnboardingStep.ActivationMode, flow.state.value.step)
        assertTrue(flow.state.value.dashboardOnlyEligible)

        flow.dispatch(OnboardingIntent.ModeSelected(ActivationMode.DashboardOnly))

        assertEquals(OnboardingStep.Success, flow.state.value.step)
        assertEquals(
            ActivationMode.DashboardOnly,
            flow.state.value.draft.mode,
        )
    }

    @Test
    fun `an unlisted account provider is never chosen in onboarding`() {
        // An AdGuard device is put on the phone from its device page only (plan 2026-12-13, Task 2).
        val flow = OnboardingFlow(DnsProviderCatalog.default)
        flow.dispatch(OnboardingIntent.Continue)

        flow.dispatch(OnboardingIntent.ProviderSelected(DnsProviderSelection.Enhanced(DnsProviderCatalog.ADGUARD_ACCOUNT)))

        assertEquals(OnboardingStep.Provider, flow.state.value.step)
        assertEquals(null, flow.state.value.draft.providerSelection)
    }

    @Test
    fun `back transitions follow the actual branch`() {
        val flow = OnboardingFlow(DnsProviderCatalog.default)
        flow.dispatch(OnboardingIntent.Continue)
        flow.dispatch(
            OnboardingIntent.ProviderSelected(
                DnsProviderSelection.Enhanced(ProviderId("nextdns"))
            )
        )
        flow.dispatch(OnboardingIntent.ProviderLoginCompleted("29a59d"))
        flow.dispatch(OnboardingIntent.ModeSelected(ActivationMode.PrivilegedDnsControl))

        assertEquals(OnboardingStep.ActivationMethod, flow.state.value.step)
        flow.dispatch(OnboardingIntent.Back)
        assertEquals(OnboardingStep.ActivationMode, flow.state.value.step)
        flow.dispatch(OnboardingIntent.Back)
        assertEquals(OnboardingStep.ProviderLogin, flow.state.value.step)
    }

    @Test
    fun `non-sensitive draft can be restored after process recreation`() {
        val original = OnboardingFlow(DnsProviderCatalog.default)
        original.dispatch(OnboardingIntent.Continue)
        original.dispatch(
            OnboardingIntent.ProviderSelected(
                DnsProviderSelection.Enhanced(ProviderId("nextdns"))
            )
        )
        original.dispatch(OnboardingIntent.ProviderLoginCompleted("29a59d"))

        val restored = OnboardingFlow(
            catalog = DnsProviderCatalog.default,
            initialState = original.state.value,
        )

        assertEquals(original.state.value, restored.state.value)
        assertEquals(OnboardingStep.ActivationMode, restored.state.value.step)
    }

    // --- First run with an AdGuard DNS account (Slice 7c, Task 6) ---

    private fun signedInWithAdGuard() = OnboardingFlow(DnsProviderCatalog.default).apply {
        dispatch(OnboardingIntent.Continue)
        dispatch(OnboardingIntent.AdGuardSignInCompleted)
    }

    @Test
    fun `after the AdGuard sign-in the user chooses how to use the app`() {
        val flow = signedInWithAdGuard()

        assertEquals(OnboardingStep.ActivationMode, flow.state.value.step)
        assertTrue(flow.state.value.dashboardOnlyEligible)
        assertEquals("no Private DNS provider is chosen for the user", null, flow.state.value.draft.providerSelection)
    }

    @Test
    fun `an AdGuard account works without the permission`() {
        val flow = signedInWithAdGuard()

        flow.dispatch(OnboardingIntent.ModeSelected(ActivationMode.DashboardOnly))

        assertEquals(OnboardingStep.Success, flow.state.value.step)
        assertEquals(AfterOnboarding.Home, flow.state.value.draft.afterOnboarding())
    }

    @Test
    fun `with the permission set-up ends on the devices page to choose this phone's device`() {
        val flow = signedInWithAdGuard()

        flow.dispatch(OnboardingIntent.ModeSelected(ActivationMode.PrivilegedDnsControl))
        flow.dispatch(OnboardingIntent.ActivationMethodSelected(PrivilegedMethod.Shizuku))
        flow.dispatch(OnboardingIntent.ActivationGranted)

        assertEquals(OnboardingStep.Success, flow.state.value.step)
        assertEquals(AfterOnboarding.AdGuardDevices, flow.state.value.draft.afterOnboarding())
    }

    @Test
    fun `back from an AdGuard set-up returns to the provider list`() {
        val flow = signedInWithAdGuard()
        flow.dispatch(OnboardingIntent.ModeSelected(ActivationMode.PrivilegedDnsControl))

        flow.dispatch(OnboardingIntent.Back)
        assertEquals(OnboardingStep.ActivationMode, flow.state.value.step)
        flow.dispatch(OnboardingIntent.Back)
        assertEquals(OnboardingStep.Provider, flow.state.value.step)
    }

    @Test
    fun `choosing another provider after all leaves nothing of the AdGuard choice`() {
        val flow = signedInWithAdGuard()
        flow.dispatch(OnboardingIntent.Back)

        flow.dispatch(OnboardingIntent.ProviderSelected(DnsProviderSelection.Custom("dns.example")))

        assertFalse(flow.state.value.draft.adGuardAccount)
        assertFalse(flow.state.value.dashboardOnlyEligible)
        assertEquals(OnboardingStep.ActivationMethod, flow.state.value.step)
    }

    @Test
    fun `an AdGuard sign-in counts only on the provider step`() {
        val flow = OnboardingFlow(DnsProviderCatalog.default)

        flow.dispatch(OnboardingIntent.AdGuardSignInCompleted)

        assertEquals(OnboardingFlowState(), flow.state.value)
    }

    @Test
    fun `other set-ups end on Home`() {
        assertEquals(AfterOnboarding.Home, OnboardingDraft(mode = ActivationMode.PrivilegedDnsControl).afterOnboarding())
    }

    @Test
    fun `finishing never chooses a Private DNS provider for an AdGuard account`() {
        for (mode in ActivationMode.entries) {
            assertEquals(OnboardingDns.LeaveAsIs, OnboardingDraft(mode = mode, adGuardAccount = true).dnsToSave())
        }
    }

    @Test
    fun `finishing saves what the other set-ups chose, and nothing while a choice is missing`() {
        val nextDns = DnsProviderSelection.Enhanced(ProviderId("nextdns"))
        val custom = DnsProviderSelection.Custom("dns.example")

        assertEquals(OnboardingDns.NextDnsProfile("29a59d"), OnboardingDraft(nextDns, nextDnsProfileId = "29a59d").dnsToSave())
        assertEquals(OnboardingDns.Provider(custom), OnboardingDraft(custom).dnsToSave())
        assertEquals(null, OnboardingDraft(nextDns).dnsToSave())
        assertEquals(null, OnboardingDraft().dnsToSave())
    }
}
