package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What "Set up this device" offers for each kind of device (plan 2026-12-26-adguard-device-extras, Task 5). */
class AdGuardSetUpTest {

    @Test
    fun `each kind of device gets what it can use, the best first`() {
        assertEquals(listOf(AdGuardSetUpWay.PrivateDnsHostname), setUpWays(AdGuardLinkDeviceType.Android, dohPasswordOnly = false))
        listOf(AdGuardLinkDeviceType.Ios, AdGuardLinkDeviceType.Mac).forEach { type ->
            assertEquals(listOf(AdGuardSetUpWay.AppleProfile, AdGuardSetUpWay.DohAddress), setUpWays(type, false))
        }
        assertEquals(AdGuardSetUpWay.DohAddress, setUpWays(AdGuardLinkDeviceType.Windows, false).first())
        assertEquals(AdGuardSetUpWay.DotAddress, setUpWays(AdGuardLinkDeviceType.Router, false).first())
        // Android TV and Google TV have Private DNS, but mostly no setting for it.
        val byAddress = listOf(AdGuardSetUpWay.PlainAddresses, AdGuardSetUpWay.LinkedIp)
        assertEquals(byAddress, setUpWays(AdGuardLinkDeviceType.GameConsole, false))
        assertEquals("an Apple TV is a TV too", byAddress + AdGuardSetUpWay.AppleProfile, setUpWays(AdGuardLinkDeviceType.SmartTv, false))
        AdGuardLinkDeviceType.entries.forEach { type -> assertTrue("$type", setUpWays(type, false).isNotEmpty()) }
    }

    @Test
    fun `nothing is offered that would leave the device unfiltered`() {
        AdGuardLinkDeviceType.entries.forEach { type ->
            assertEquals("$type", emptyList<AdGuardSetUpWay>(), setUpWays(type, dohPasswordOnly = true))
        }
    }

    @Test
    fun `the profile's file is named after the device, without what a file name can't hold`() {
        assertEquals("Mia's iPhone.mobileconfig".replace("'", ""), profileFileName("Mia's iPhone"))
        assertEquals("Büro-Mac 2.mobileconfig", profileFileName("Büro-Mac 2"))
        assertEquals("a b.mobileconfig", profileFileName(" a/\\:*?\"<>| b.. "))
        assertEquals("AdGuard DNS.mobileconfig", profileFileName("🍎/"))
    }

    @Test
    fun `exported rules are named after their server`() {
        assertEquals("Default rules.txt", rulesFileName("Default"))
        assertEquals("Kids home rules.txt", rulesFileName(" Kids / home: "))
        assertEquals("rules.txt", rulesFileName("???"))
    }
}
