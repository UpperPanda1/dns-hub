package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdGuardAppleProfileTest {
    private fun wifi(text: String, have: List<String> = emptyList()) = addProfileEntries(AdGuardProfileList.Wifi, text, have)
    private fun domains(text: String, have: List<String> = emptyList()) = addProfileEntries(AdGuardProfileList.Domains, text, have)
    private fun AdGuardProfileAdded.list() = (this as AdGuardProfileAdded.All).entries
    private fun AdGuardProfileAdded.error() = (this as AdGuardProfileAdded.Refused).error

    @Test
    fun `a Wi-Fi name is taken as it is called, commas and spaces inside included`() {
        assertEquals(listOf("Café, 2nd \"floor\""), wifi(" Café, 2nd \"floor\" ").list())
        assertEquals("case counts for a Wi-Fi name", listOf("Home", "HOME"), wifi("HOME", listOf("Home")).list())
    }

    /** AdGuard puts an empty name into the profile as it is [live 2027-01-01]. */
    @Test
    fun `nothing, a name twice and one no Wi-Fi can have are refused`() {
        assertEquals(AdGuardProfileEntryError.Empty, wifi("  ").error())
        assertEquals(AdGuardProfileEntryError.Taken, wifi("Home", listOf("Home")).error())
        assertEquals(listOf("a".repeat(32)), wifi("a".repeat(32)).list())
        assertEquals(AdGuardProfileEntryError.TooLong, wifi("a".repeat(33)).error())
        assertEquals("32 bytes, not letters", AdGuardProfileEntryError.TooLong, wifi("ü".repeat(17)).error())
    }

    /** AdGuard takes `not a domain` and `https://x.com/y` without a word, and the iPhone then looks for a site of that name [live 2027-01-01]. */
    @Test
    fun `several domains at once, tidied up`() {
        assertEquals(listOf("example.com", "bank.example", "x.com"), domains("Example.COM., bank.example\nhttps://x.com/y").list())
        assertEquals("the profile covers subdomains anyway", listOf("corp.example"), domains("*.corp.example").list())
        assertEquals("as DNS carries it", listOf("xn--mnchen-3ya.de"), domains("münchen.de").list())
        assertEquals("once", listOf("a.com", "b.com"), domains("a.com b.com A.com", listOf("a.com")).list())
    }

    @Test
    fun `one wrong domain stops them all, and is named`() {
        val refused = domains("good.example not_a_domain, other.example") as AdGuardProfileAdded.Refused
        assertEquals(AdGuardProfileEntryError.NotDomain, refused.error)
        assertEquals("not_a_domain", refused.entry)
        assertEquals(AdGuardProfileEntryError.Empty, domains(" , ").error())
        assertEquals(AdGuardProfileEntryError.Taken, domains("a.com", listOf("a.com")).error())
        assertEquals(AdGuardProfileEntryError.NotDomain, domains("com").error())
        assertEquals(AdGuardProfileEntryError.NotDomain, domains("192.0.2.1").error())
    }

    @Test
    fun `a Wi-Fi name isn't printed`() {
        assertEquals("AdGuardAppleProfile(Https, 1 wifi, 1 domains)", AdGuardAppleProfile(wifi = listOf("My street 5"), domains = listOf("a.com")).toString())
    }

    @Test
    fun `only the address AdGuard gives for a profile is taken for a link`() {
        val path = "/public_api/v1/settings/28e7f478-bbeb-45b3-a019-a01a3004d369/doh_mobileconfig.xml"
        assertEquals("https://api.adguard-dns.io$path", appleProfileLink(path, AdGuardProfileProtocol.Https))
        assertNull("the other protocol", appleProfileLink(path, AdGuardProfileProtocol.Tls))
        listOf(null, "", "https://evil.example$path", "//evil.example$path", "$path?x=1", path.replace("28e7", "../"), "/other").forEach {
            assertNull(it, appleProfileLink(it, AdGuardProfileProtocol.Https))
        }
    }
}
