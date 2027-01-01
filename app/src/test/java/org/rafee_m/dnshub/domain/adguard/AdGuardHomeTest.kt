package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Home may say about this phone, and the change against the period before (plan 2026-12-24-adguard-home, Task 2). */
class AdGuardHomeTest {

    private fun status(
        use: AdGuardPhoneDeviceUse = AdGuardPhoneDeviceUse.OtherDevice,
        dnsOn: Boolean = true,
        account: Boolean? = true,
        server: Boolean? = true,
        device: Boolean? = true,
        dohPasswordOnly: Boolean? = false,
        filtersNothing: Boolean? = false,
        limit: AdGuardRequestLimit? = AdGuardRequestLimit.Fine,
        vpn: Boolean = false,
    ) = adGuardPhoneStatus(
        use, dnsOn, accountOn = account, serverOn = server, deviceOn = device, dohPasswordOnly = dohPasswordOnly, serverFiltersNothing = filtersNothing,
        requestLimit = limit, vpnOn = vpn,
    )

    @Test
    fun `with a VPN nothing is promised, and what is off is still said`() {
        assertEquals(AdGuardPhoneStatus.Connected, status(vpn = true))
        assertEquals(AdGuardPhoneStatus.AccountOff, status(vpn = true, account = false))
        assertEquals(AdGuardPhoneStatus.RequestsUsedUp, status(vpn = true, limit = AdGuardRequestLimit.UsedUp))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(vpn = true, dnsOn = false))
    }

    @Test
    fun `protected only when Private DNS and all three switches are known to be on`() {
        assertEquals(AdGuardPhoneStatus.Protected, status())
        assertEquals(AdGuardPhoneStatus.Protected, status(use = AdGuardPhoneDeviceUse.ThisDevice))
        assertEquals("an API key can't see it", AdGuardPhoneStatus.Connected, status(account = null))
        assertEquals(AdGuardPhoneStatus.Connected, status(server = null))
        assertEquals(AdGuardPhoneStatus.Connected, status(device = null))
    }

    @Test
    fun `a used-up month protects nobody, and no switch would help`() {
        val usedUp = AdGuardRequestLimit.UsedUp
        assertEquals(AdGuardPhoneStatus.RequestsUsedUp, status(limit = usedUp))
        assertEquals("an API key sees the limit", AdGuardPhoneStatus.RequestsUsedUp, status(limit = usedUp, account = null))
        assertEquals("switching on wouldn't help", AdGuardPhoneStatus.RequestsUsedUp, status(limit = usedUp, account = false, server = false, device = false))
        assertTrue(AdGuardPhoneStatus.RequestsUsedUp.blocksNothing)
    }

    @Test
    fun `what keeps this phone away from AdGuard comes before the limit`() {
        val usedUp = AdGuardRequestLimit.UsedUp
        assertEquals(AdGuardPhoneStatus.OtherProvider, status(use = AdGuardPhoneDeviceUse.NotAdGuard, limit = usedUp))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(dnsOn = false, limit = usedUp))
        assertEquals(AdGuardPhoneStatus.DohPasswordOnly, status(dohPasswordOnly = true, limit = usedUp))
    }

    @Test
    fun `nearly used up is still protected, an unknown limit is no promise`() {
        assertEquals(AdGuardPhoneStatus.Protected, status(limit = AdGuardRequestLimit.NearlyUsedUp))
        assertEquals(AdGuardPhoneStatus.Connected, status(limit = null))
        assertEquals(AdGuardPhoneStatus.ServerOff, status(server = false, limit = null))
    }

    @Test
    fun `each switch that is off has its own answer`() {
        assertEquals(AdGuardPhoneStatus.AccountOff, status(account = false))
        assertEquals(AdGuardPhoneStatus.DeviceOff, status(device = false))
        assertEquals(AdGuardPhoneStatus.ServerOff, status(server = false))
    }

    @Test
    fun `a switch that is off is said also when another one is unknown`() {
        assertEquals(AdGuardPhoneStatus.DeviceOff, status(account = null, device = false))
        assertEquals(AdGuardPhoneStatus.ServerOff, status(account = null, server = false, device = null))
    }

    @Test
    fun `the first thing to fix comes first`() {
        assertEquals(AdGuardPhoneStatus.AccountOff, status(account = false, server = false, device = false))
        assertEquals(AdGuardPhoneStatus.DeviceOff, status(server = false, device = false))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(dnsOn = false, account = false))
        assertEquals(
            AdGuardPhoneStatus.OtherProvider,
            status(use = AdGuardPhoneDeviceUse.NotAdGuard, dnsOn = false, account = false),
        )
    }

    @Test
    fun `an unknown device is said, but only while Private DNS is on`() {
        assertEquals(AdGuardPhoneStatus.UnknownDevice, status(use = AdGuardPhoneDeviceUse.UnknownDevice, account = false))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(use = AdGuardPhoneDeviceUse.UnknownDevice, dnsOn = false))
    }

    @Test
    fun `a device that accepts only DoH with a password doesn't protect this phone, whatever the switches say`() {
        assertEquals(AdGuardPhoneStatus.DohPasswordOnly, status(dohPasswordOnly = true))
        assertEquals("first: until then no switch counts for this phone", AdGuardPhoneStatus.DohPasswordOnly, status(account = false, dohPasswordOnly = true))
        assertEquals(AdGuardPhoneStatus.DohPasswordOnly, status(account = null, server = null, device = null, dohPasswordOnly = true))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(dnsOn = false, dohPasswordOnly = true))
        assertEquals(AdGuardPhoneStatus.OtherProvider, status(use = AdGuardPhoneDeviceUse.NotAdGuard, dohPasswordOnly = true))
    }

    @Test
    fun `not known whether it accepts this phone is no promise`() {
        assertEquals(AdGuardPhoneStatus.Connected, status(dohPasswordOnly = null))
        assertEquals(AdGuardPhoneStatus.DeviceOff, status(device = false, dohPasswordOnly = null))
    }

    @Test
    fun `nothing is blocked for certain in exactly six cases`() {
        assertEquals(
            setOf(
                AdGuardPhoneStatus.DohPasswordOnly, AdGuardPhoneStatus.RequestsUsedUp, AdGuardPhoneStatus.AccountOff, AdGuardPhoneStatus.DeviceOff,
                AdGuardPhoneStatus.ServerOff, AdGuardPhoneStatus.NothingOn,
            ),
            AdGuardPhoneStatus.entries.filter { it.blocksNothing }.toSet(),
        )
    }

    @Test
    fun `the change is the website's number`() {
        assertEquals(7, changePercent(before = 163, now = 175)) // live 2026-12-24, "+ 7 %"
        assertEquals(-13, changePercent(before = 30, now = 26)) // live 2026-12-24, "- 13 %"
        assertEquals(100, changePercent(before = 5, now = 10))
    }

    @Test
    fun `no change is shown where there is nothing to compare`() {
        assertNull("nothing before", changePercent(before = 0, now = 5))
        assertNull("nothing now", changePercent(before = 5, now = 0))
        assertNull(changePercent(before = 5, now = 5))
        assertNull("not known", changePercent(before = null, now = 5))
        assertNull("0 % says nothing", changePercent(before = 1000, now = 1001))
    }

    @Test
    fun `a server that filters nothing protects nobody, whatever the switches say`() {
        assertEquals(AdGuardPhoneStatus.NothingOn, status(filtersNothing = true))
        assertEquals("an API key sees it too", AdGuardPhoneStatus.NothingOn, status(account = null, filtersNothing = true))
        assertTrue(AdGuardPhoneStatus.NothingOn.blocksNothing)
        assertEquals("the switch above comes first", AdGuardPhoneStatus.ServerOff, status(server = false, filtersNothing = true))
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, status(dnsOn = false, filtersNothing = true))
    }

    @Test
    fun `not protected while nobody knows whether the server filters`() {
        assertEquals(AdGuardPhoneStatus.Connected, status(filtersNothing = null))
    }
}
