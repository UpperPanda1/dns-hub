package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of the Advanced page (plan 2026-12-25-adguard-advanced, Task 1); every limit measured live 2026-12-25. */
class AdGuardAdvancedTest {

    // --- how blocked domains are answered ---

    private fun custom(ipv4: String, ipv6: String) = checkBlockingAnswer(AdGuardBlockingAnswer.CustomIp, ipv4, ipv6)
    private fun valid(ipv4: String?, ipv6: String?) = AdGuardAnswerInput.Valid(AdGuardBlockingAnswer.CustomIp, ipv4, ipv6)

    @Test
    fun `one address is enough and spaces around it are dropped`() {
        assertEquals(valid("203.0.113.9", null), custom(" 203.0.113.9 ", ""))
        assertEquals(valid(null, "2001:db8::9"), custom("  ", "2001:db8::9"))
        assertEquals(valid("203.0.113.9", "2001:db8::9"), custom("203.0.113.9", "2001:db8::9"))
    }

    @Test
    fun `custom IP without any address is not enough`() {
        assertEquals(AdGuardAnswerInput.AddressMissing, custom("", " "))
    }

    @Test
    fun `addresses AdGuard accepts are accepted as typed`() {
        assertEquals(valid("0.0.0.0", "::"), custom("0.0.0.0", "::"))
        assertEquals(valid("192.168.1.10", "2001:DB8:0::9"), custom("192.168.1.10", "2001:DB8:0::9"))
        assertEquals(valid(null, "::ffff:203.0.113.9"), custom("", "::ffff:203.0.113.9"))
    }

    @Test
    fun `a wrong address names its field`() {
        listOf("1.2.3", "01.2.3.4", "1.2.3.256", "example.com", "2001:db8::9").forEach {
            assertEquals(it, AdGuardAnswerInput.Invalid(ipv4Wrong = true, ipv6Wrong = false), custom(it, "2001:db8::9"))
        }
        listOf("fe80::1%eth0", "203.0.113.9", "2001:db8", "x::1", "2001:db8::٩").forEach {
            assertEquals(it, AdGuardAnswerInput.Invalid(ipv4Wrong = false, ipv6Wrong = true), custom("203.0.113.9", it))
        }
        assertEquals(AdGuardAnswerInput.Invalid(ipv4Wrong = true, ipv6Wrong = true), custom("2001:db8::9", "203.0.113.9"))
        // One right address doesn't make up for a wrong one beside it.
        assertEquals(AdGuardAnswerInput.Invalid(ipv4Wrong = true, ipv6Wrong = false), custom("x", ""))
    }

    @Test
    fun `addresses left over in the fields don't matter for the other answers`() {
        listOf(AdGuardBlockingAnswer.ZeroIp, AdGuardBlockingAnswer.Refused, AdGuardBlockingAnswer.NxDomain).forEach {
            assertEquals(AdGuardAnswerInput.Valid(it, null, null), checkBlockingAnswer(it, "203.0.113.9", "nonsense"))
        }
    }

    @Test
    fun `addresses never stand in a log line`() {
        assertFalse("203.0.113.9" in custom("203.0.113.9", "").toString())
    }

    // --- TTL ---

    @Test
    fun `the TTL is a whole number from 0 to 3600`() {
        assertEquals(0, parseBlockTtl("0"))
        assertEquals(3600, parseBlockTtl("3600"))
        assertEquals(60, parseBlockTtl(" 60 "))
        assertEquals(60, parseBlockTtl("0060"))
        listOf("", " ", "-1", "3601", "1.5", "1e2", "99999999999", "٣", "+5", "6 0").forEach { assertNull(it, parseBlockTtl(it)) }
    }

    // --- link generator ---

    private fun link(
        name: String,
        protocol: AdGuardLinkProtocol = AdGuardLinkProtocol.DoH,
        type: AdGuardLinkDeviceType = AdGuardLinkDeviceType.Android,
        serverId: String = "d37dacd6",
    ) = autoConnectLink(autoConnect = true, protocol, type, serverId, name)

    private fun made(name: String) = (link(name) as? AdGuardLinkInput.Valid)?.address

    @Test
    fun `the three forms are the ones of AdGuard's help`() {
        assertEquals(
            AdGuardLinkInput.Valid("tls://adr-d37dacd6-AdGuard-Test-Device.d.adguard-dns.com", "adr-d37dacd6-AdGuard-Test-Device.d.adguard-dns.com"),
            link("AdGuard Test Device", AdGuardLinkProtocol.DoT),
        )
        assertEquals(
            AdGuardLinkInput.Valid("https://d.adguard-dns.com/dns-query/win-d37dacd6-John-Doe", null),
            link("John Doe", AdGuardLinkProtocol.DoH, AdGuardLinkDeviceType.Windows),
        )
        assertEquals(
            AdGuardLinkInput.Valid("quic://ios-d37dacd6-Mary-Sue.d.adguard-dns.com", null),
            link("Mary Sue", AdGuardLinkProtocol.DoQ, AdGuardLinkDeviceType.Ios),
        )
    }

    @Test
    fun `there is no link unless AdGuard is known to add the device`() {
        // With the switch off a link works, but without any filtering and without an error.
        listOf(false, null).forEach {
            assertEquals(AdGuardLinkInput.SwitchOff, autoConnectLink(it, AdGuardLinkProtocol.DoT, AdGuardLinkDeviceType.Android, "d37dacd6", "TV"))
        }
    }

    @Test
    fun `every device type has AdGuard's short form`() {
        val codes = AdGuardLinkDeviceType.entries.map { (link("a", type = it) as AdGuardLinkInput.Valid).address.substringAfterLast('/').substringBefore('-') }
        assertEquals(listOf("adr", "ios", "win", "mac", "lnx", "rtr", "stv", "gam", "otr"), codes)
    }

    @Test
    fun `a space becomes a hyphen and a hyphen two`() {
        assertEquals("https://d.adguard-dns.com/dns-query/adr-d37dacd6-my--box-2", made("my-box 2"))
        assertEquals("https://d.adguard-dns.com/dns-query/adr-d37dacd6-my-box", made("  my   box "))
    }

    @Test
    fun `50 characters fit, counted as they stand in the link`() {
        assertEquals("https://d.adguard-dns.com/dns-query/adr-d37dacd6-" + "a".repeat(50), made("a".repeat(50)))
        assertEquals(AdGuardLinkInput.Invalid(AdGuardLinkNameError.TooLong), link("a".repeat(51)))
        // 50 typed characters, but the hyphen counts twice.
        assertEquals(AdGuardLinkInput.Invalid(AdGuardLinkNameError.TooLong), link("a".repeat(24) + "-" + "a".repeat(25)))
    }

    @Test
    fun `names a link can't carry are refused with the reason`() {
        listOf("Büro", "my_box", "a.b", "a/b", "tv\uD83D\uDCFA", "٣").forEach {
            assertEquals(it, AdGuardLinkInput.Invalid(AdGuardLinkNameError.Characters), link(it))
        }
        // "a -b" and "a- b" would both be "a---b", and nobody can tell which it was.
        listOf("-a", "a-", "a -b", "a- b", "a--b").forEach {
            assertEquals(it, AdGuardLinkInput.Invalid(AdGuardLinkNameError.Hyphen), link(it))
        }
        assertEquals(AdGuardLinkInput.Empty, link("  "))
    }

    @Test
    fun `a link carries the server's id, so it never stands in a log line`() {
        assertFalse("d37dacd6" in link("a").toString())
    }

    // --- which device added itself with a link ---

    @Test
    fun `a device added by a link has the link as its address`() {
        AdGuardLinkDeviceType.entries.forEach { type ->
            assertTrue(type.name, isLinkHost("${type.code}-45295d9c-tv.d.adguard-dns.com", "45295d9c"))
        }
        assertTrue(isLinkHost("ADR-45295D9C-Living-Room.d.adguard-dns.com", "45295d9c"))
    }

    @Test
    fun `any other address is not a link`() {
        assertFalse(isLinkHost("d1f8a114.d.adguard-dns.com", "45295d9c"))
        // Another server's link, a type AdGuard doesn't have, and the id without a name after it.
        assertFalse(isLinkHost("adr-fbe8acab-tv.d.adguard-dns.com", "45295d9c"))
        assertFalse(isLinkHost("xyz-45295d9c-tv.d.adguard-dns.com", "45295d9c"))
        assertFalse(isLinkHost("adr-45295d9c.d.adguard-dns.com", "45295d9c"))
        assertFalse(isLinkHost(null, "45295d9c"))
        assertFalse(isLinkHost("adr-45295d9c-tv.d.adguard-dns.com", null))
    }
}
