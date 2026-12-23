package org.rafee_m.dnshub.ui.screens

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationScreenFlowTest {
    @Test
    fun `reactivation opens method selection and chosen method`() {
        assertEquals(
            ActivationScreenPage.Method,
            reduceActivationScreenPage(
                ActivationScreenPage.Overview,
                ActivationScreenIntent.Reactivate,
            ),
        )
        assertEquals(
            ActivationScreenPage.Adb,
            reduceActivationScreenPage(
                ActivationScreenPage.Method,
                ActivationScreenIntent.UseAdb,
            ),
        )
        assertEquals(
            ActivationScreenPage.Shizuku,
            reduceActivationScreenPage(
                ActivationScreenPage.Method,
                ActivationScreenIntent.UseShizuku,
            ),
        )
    }

    @Test
    fun `back follows the active activation branch`() {
        assertEquals(
            ActivationScreenPage.Method,
            reduceActivationScreenPage(
                ActivationScreenPage.Adb,
                ActivationScreenIntent.Back,
            ),
        )
        assertEquals(
            ActivationScreenPage.Method,
            reduceActivationScreenPage(
                ActivationScreenPage.Shizuku,
                ActivationScreenIntent.Back,
            ),
        )
        assertEquals(
            ActivationScreenPage.Overview,
            reduceActivationScreenPage(
                ActivationScreenPage.Method,
                ActivationScreenIntent.Back,
            ),
        )
    }

    @Test
    fun `permission grant after an activation attempt opens success`() {
        assertEquals(
            ActivationScreenPage.Success,
            reduceActivationScreenPage(
                ActivationScreenPage.Adb,
                ActivationScreenIntent.PermissionGranted,
            ),
        )
        assertEquals(
            ActivationScreenPage.Overview,
            reduceActivationScreenPage(
                ActivationScreenPage.Overview,
                ActivationScreenIntent.PermissionGranted,
            ),
        )
    }

    @Test
    fun `forced activation can fall back only for an eligible NextDNS session`() {
        assertEquals(
            ActivationExitPolicy.SwitchToDashboardOnly,
            forcedActivationExitPolicy(dashboardOnlyEligible = true),
        )
        assertEquals(
            ActivationExitPolicy.Blocked,
            forcedActivationExitPolicy(dashboardOnlyEligible = false),
        )
    }

    @Test
    fun `control-only switch is hidden after activation outside debug builds`() {
        assertFalse(
            shouldOfferDashboardOnlySwitch(
                mode = ActivationMode.PrivilegedDnsControl,
                dashboardOnlyEligible = true,
                canControlPrivateDns = true,
                isDebugBuild = false,
            )
        )
        assertTrue(
            shouldOfferDashboardOnlySwitch(
                mode = ActivationMode.PrivilegedDnsControl,
                dashboardOnlyEligible = true,
                canControlPrivateDns = true,
                isDebugBuild = true,
            )
        )
        assertTrue(
            shouldOfferDashboardOnlySwitch(
                mode = ActivationMode.PrivilegedDnsControl,
                dashboardOnlyEligible = true,
                canControlPrivateDns = false,
                isDebugBuild = false,
            )
        )
        assertFalse(
            shouldOfferDashboardOnlySwitch(
                mode = ActivationMode.PrivilegedDnsControl,
                dashboardOnlyEligible = false,
                canControlPrivateDns = false,
                isDebugBuild = true,
            )
        )
    }

    @Test
    fun `resolved warning keeps activation visible until success is acknowledged`() {
        assertTrue(
            updatedForcedActivationVisibility(
                currentlyVisible = true,
                previouslyRequired = true,
                currentlyRequired = false,
            )
        )
        assertTrue(
            updatedForcedActivationVisibility(
                currentlyVisible = false,
                previouslyRequired = false,
                currentlyRequired = true,
            )
        )
        assertFalse(
            updatedForcedActivationVisibility(
                currentlyVisible = false,
                previouslyRequired = false,
                currentlyRequired = false,
            )
        )
    }

    @Test
    fun `control-only mode switches to privileged only after an activation attempt`() {
        assertTrue(
            shouldSwitchToPrivilegedModeOnGrant(
                page = ActivationScreenPage.Shizuku,
                mode = ActivationMode.DashboardOnly,
            )
        )
        assertFalse(
            shouldSwitchToPrivilegedModeOnGrant(
                page = ActivationScreenPage.Overview,
                mode = ActivationMode.DashboardOnly,
            )
        )
        assertFalse(
            shouldSwitchToPrivilegedModeOnGrant(
                page = ActivationScreenPage.Adb,
                mode = ActivationMode.PrivilegedDnsControl,
            )
        )
    }
}
