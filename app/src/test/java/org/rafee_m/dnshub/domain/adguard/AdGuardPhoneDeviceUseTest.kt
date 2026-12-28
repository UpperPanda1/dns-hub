package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Task 2 (plan 2026-12-13): how this phone relates to an AdGuard device, from the phone's **setting** (provider and
 * saved hostname), like NextDNS's `phoneProfileUse`. Several AdGuard logins can be added; each only lists its own
 * devices, so a phone that uses another login's device must not read as "this device" nor as one of this login's.
 */
class AdGuardPhoneDeviceUseTest {
    private val mine = "1a2b3c4d.d.adguard-dns.com"
    private val myOther = "5e6f7a8b.d.adguard-dns.com"
    private val otherLogin = "9c0d1e2f.d.adguard-dns.com"
    private val accountDevices = listOf(mine, myOther)

    @Test
    fun `the device in the phone's setting under the AdGuard account provider is this phone's`() {
        assertEquals(
            AdGuardPhoneDeviceUse.ThisDevice,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = true, phoneHost = mine, accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `hostnames compare without case`() {
        assertEquals(
            AdGuardPhoneDeviceUse.ThisDevice,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = true, phoneHost = mine.uppercase(), accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `another device of the same account is another device`() {
        assertEquals(
            AdGuardPhoneDeviceUse.OtherDevice,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = true, phoneHost = myOther, accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `a saved AdGuard hostname under another provider is not AdGuard`() {
        // The AdGuard device hostname stays saved after switching the phone to NextDNS or a public server.
        assertEquals(
            AdGuardPhoneDeviceUse.NotAdGuard,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = false, phoneHost = mine, accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `a device of another AdGuard login or a removed one is unknown to this account`() {
        assertEquals(
            AdGuardPhoneDeviceUse.UnknownDevice,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = true, phoneHost = otherLogin, accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `the list-level answer has no device of its own`() {
        // The Devices list asks with no device: only "is the phone's device one of mine" matters there.
        assertEquals(
            AdGuardPhoneDeviceUse.OtherDevice,
            adGuardPhoneDeviceUse(null, providerIsAdGuardAccount = true, phoneHost = mine, accountDeviceHosts = accountDevices),
        )
        assertEquals(
            AdGuardPhoneDeviceUse.UnknownDevice,
            adGuardPhoneDeviceUse(null, providerIsAdGuardAccount = true, phoneHost = otherLogin, accountDeviceHosts = accountDevices),
        )
    }

    @Test
    fun `the AdGuard account provider with no saved hostname is unknown`() {
        assertEquals(
            AdGuardPhoneDeviceUse.UnknownDevice,
            adGuardPhoneDeviceUse(mine, providerIsAdGuardAccount = true, phoneHost = null, accountDeviceHosts = accountDevices),
        )
    }

    // --- what the page says about it (first run on Android, 2026-12-28: "uses this device" with Private DNS off) ---

    private fun line(
        thisDevice: Boolean = true,
        privateDnsOn: Boolean? = true,
        closed: Boolean = false,
        hasHostname: Boolean = true,
        canControl: Boolean = true,
    ) = adGuardPhoneLine(thisDevice, privateDnsOn, closed, hasHostname, canControl)

    @Test
    fun `the phone uses its device only while Private DNS is on`() {
        assertEquals(AdGuardPhoneLine.UsesIt, line(privateDnsOn = true))
        assertEquals(AdGuardPhoneLine.NotOn, line(privateDnsOn = false))
    }

    @Test
    fun `where the app does not manage Private DNS it promises nothing`() {
        assertEquals(AdGuardPhoneLine.Chosen, line(privateDnsOn = null))
        assertEquals(AdGuardPhoneLine.Chosen, line(privateDnsOn = null, canControl = false))
    }

    @Test
    fun `a device that takes only a DoH password is the first thing to say`() {
        assertEquals(AdGuardPhoneLine.UsesItClosed, line(closed = true))
        assertEquals(AdGuardPhoneLine.UsesItClosed, line(closed = true, privateDnsOn = false))
        assertEquals(AdGuardPhoneLine.Closed, line(thisDevice = false, closed = true))
        assertEquals(AdGuardPhoneLine.NoHostname, line(thisDevice = false, closed = true, hasHostname = false))
    }

    @Test
    fun `another device says what is needed to use it`() {
        assertEquals(AdGuardPhoneLine.NoHostname, line(thisDevice = false, hasHostname = false))
        assertEquals(AdGuardPhoneLine.NeedsPermission, line(thisDevice = false, canControl = false))
        assertEquals(AdGuardPhoneLine.UsesOther, line(thisDevice = false))
        assertEquals("the switch on Home is about the device in use", AdGuardPhoneLine.UsesOther, line(thisDevice = false, privateDnsOn = false))
    }
}
