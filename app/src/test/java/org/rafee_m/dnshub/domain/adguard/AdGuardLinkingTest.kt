package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a status means and what is asked before an address is linked (plan 2026-12-31-adguard-linked-ip, Task 1). */
class AdGuardLinkingTest {

    private val home = "203.0.113.7"

    @Test
    fun `each status AdGuard has`() {
        assertEquals(AdGuardAddressUse.Free, addressUse("FREE", null))
        assertEquals(AdGuardAddressUse.ThisDevice, addressUse("BUSY_SAME_DEVICE", "TV"))
        assertEquals(AdGuardAddressUse.OtherDevice("TV"), addressUse("BUSY_SAME_USER", " TV "))
        assertEquals(AdGuardAddressUse.OtherDevice(null), addressUse("BUSY_SAME_USER", " "))
        assertEquals(AdGuardAddressUse.OtherAccount, addressUse("BUSY_ANOTHER_USER", null))
        assertEquals(AdGuardAddressUse.NotHome, addressUse("NON_RESIDENT_ADDRESS", null))
    }

    @Test
    fun `a status AdGuard adds later, or none, is unknown`() {
        assertEquals(AdGuardAddressUse.Unknown, addressUse("QUARANTINED", null))
        assertEquals(AdGuardAddressUse.Unknown, addressUse(null, null))
    }

    @Test
    fun `only a free address or another device's can be linked`() {
        assertTrue(AdGuardConnection(home, AdGuardAddressUse.Free).canBeLinked)
        assertTrue(AdGuardConnection(home, AdGuardAddressUse.OtherDevice("TV")).canBeLinked)
        listOf(AdGuardAddressUse.ThisDevice, AdGuardAddressUse.OtherAccount, AdGuardAddressUse.NotHome, AdGuardAddressUse.Unknown).forEach {
            assertFalse("$it", AdGuardConnection(home, it).canBeLinked)
        }
    }

    @Test
    fun `at home with a free address there is nothing to ask`() =
        assertNull(linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Home, dohPasswordOnly = false))

    @Test
    fun `mobile data, a VPN, another device and a device that wants a password are asked about`() {
        assertEquals(PhoneNetwork.Other, linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Other, false)?.network)
        assertEquals(PhoneNetwork.Vpn, linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Vpn, false)?.network)
        assertEquals(AdGuardAddressUse.OtherDevice("TV"), linkDoubts(AdGuardAddressUse.OtherDevice("TV"), PhoneNetwork.Home, false)?.takenFrom)
        assertEquals(true, linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Home, true)?.notRecognized)
    }

    @Test
    fun `whether the device wants a password is unknown - asked too`() =
        assertEquals(true, linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Home, dohPasswordOnly = null)?.notRecognized)

    @Test
    fun `a yes covers what was asked and nothing else`() {
        val asked = requireNotNull(linkDoubts(AdGuardAddressUse.OtherDevice("TV"), PhoneNetwork.Other, false))
        assertTrue(null.isCoveredBy(asked))
        assertTrue(asked.isCoveredBy(asked))
        assertTrue("less than asked", linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Other, false).isCoveredBy(asked))
        assertFalse("another device", linkDoubts(AdGuardAddressUse.OtherDevice("Console"), PhoneNetwork.Other, false).isCoveredBy(asked))
        assertFalse("a VPN now", linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Vpn, false).isCoveredBy(asked))
        assertFalse("a password now", linkDoubts(AdGuardAddressUse.Free, PhoneNetwork.Other, true).isCoveredBy(asked))
        assertFalse("nothing was asked", asked.isCoveredBy(null))
    }

    @Test
    fun `home is Wi-Fi or a cable without a VPN`() {
        assertEquals(PhoneNetwork.Home, phoneNetwork(wifiOrCable = true, vpn = false))
        assertEquals("a VPN over Wi-Fi", PhoneNetwork.Vpn, phoneNetwork(wifiOrCable = true, vpn = true))
        assertEquals(PhoneNetwork.Vpn, phoneNetwork(wifiOrCable = false, vpn = true))
        assertEquals(PhoneNetwork.Other, phoneNetwork(wifiOrCable = false, vpn = false))
    }
}
