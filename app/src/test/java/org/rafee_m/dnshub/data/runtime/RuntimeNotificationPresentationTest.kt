package org.rafee_m.dnshub.data.runtime

import org.rafee_m.dnshub.data.wifi.WifiRuleStatus
import org.rafee_m.dnshub.data.wifi.WifiSsid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeNotificationPresentationTest {

    @Test
    fun `suspension takes priority over generic DNS state`() {
        val presentation = deriveRuntimeNotificationPresentation(
            reasons = setOf(
                RuntimeMonitorReason.StateNotification,
                RuntimeMonitorReason.WifiRules,
            ),
            selectedDnsActive = false,
            wifiStatus = WifiRuleStatus.Suspended(WifiSsid.fromUserInput("Home")!!),
            canToggle = true,
        )

        assertEquals(RuntimeNotificationMessage.WifiSuspended, presentation.message)
        assertTrue(presentation.showToggleAction)
    }

    @Test
    fun `rules that wait for Location don't claim to watch the network`() {
        val waiting = { reasons: Set<RuntimeMonitorReason> ->
            deriveRuntimeNotificationPresentation(
                reasons = reasons,
                selectedDnsActive = true,
                wifiStatus = WifiRuleStatus.LocationServicesDisabled,
                canToggle = true,
            ).message
        }

        assertEquals(RuntimeNotificationMessage.WifiNeedsLocation, waiting(setOf(RuntimeMonitorReason.WifiRules)))
        // Whoever wants to see the state of Private DNS still sees that.
        assertEquals(
            RuntimeNotificationMessage.DnsEnabled,
            waiting(setOf(RuntimeMonitorReason.StateNotification, RuntimeMonitorReason.WifiRules)),
        )
    }

    @Test
    fun `wifi only service explains its required notification`() {
        val presentation = deriveRuntimeNotificationPresentation(
            reasons = setOf(RuntimeMonitorReason.WifiRules),
            selectedDnsActive = true,
            wifiStatus = WifiRuleStatus.Monitoring,
            canToggle = true,
        )

        assertEquals(RuntimeNotificationMessage.WifiMonitoring, presentation.message)
    }

    @Test
    fun `state presentation reflects selected DNS and never exposes blocked action`() {
        val enabled = deriveRuntimeNotificationPresentation(
            reasons = setOf(RuntimeMonitorReason.StateNotification),
            selectedDnsActive = true,
            wifiStatus = WifiRuleStatus.Disabled,
            canToggle = true,
        )
        val blocked = deriveRuntimeNotificationPresentation(
            reasons = setOf(RuntimeMonitorReason.StateNotification),
            selectedDnsActive = false,
            wifiStatus = WifiRuleStatus.Disabled,
            canToggle = false,
        )

        assertEquals(RuntimeNotificationMessage.DnsEnabled, enabled.message)
        assertTrue(enabled.showToggleAction)
        assertEquals(RuntimeNotificationMessage.DnsDisabled, blocked.message)
        assertFalse(blocked.showToggleAction)
    }

    @Test
    fun `external DNS override is not described as active monitoring`() {
        val presentation = deriveRuntimeNotificationPresentation(
            reasons = setOf(RuntimeMonitorReason.WifiRules),
            selectedDnsActive = true,
            wifiStatus = WifiRuleStatus.ExternalChangeDetected,
            canToggle = true,
        )

        assertEquals(RuntimeNotificationMessage.WifiExternalChange, presentation.message)
    }
}
