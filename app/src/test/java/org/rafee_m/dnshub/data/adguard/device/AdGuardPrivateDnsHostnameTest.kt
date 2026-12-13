package org.rafee_m.dnshub.data.adguard.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Task 2 (plan 2026-12-13): an AdGuard device's Private DNS hostname comes from its `dns_over_tls_url`
 * (`tls://<id>.d.adguard-dns.com`, docs/API.md §3) and is never built from the device id.
 */
class AdGuardPrivateDnsHostnameTest {

    @Test
    fun `the host of a DNS-over-TLS address is the Private DNS hostname`() {
        assertEquals("1a2b3c4d.d.adguard-dns.com", adGuardPrivateDnsHostname("tls://1a2b3c4d.d.adguard-dns.com")?.ascii)
    }

    @Test
    fun `upper case and a trailing dot are normalised`() {
        assertEquals("1a2b3c4d.d.adguard-dns.com", adGuardPrivateDnsHostname("TLS://1A2B3C4D.d.AdGuard-DNS.com.")?.ascii)
    }

    @Test
    fun `the standard DNS-over-TLS port is accepted and dropped`() {
        assertEquals("1a2b3c4d.d.adguard-dns.com", adGuardPrivateDnsHostname("tls://1a2b3c4d.d.adguard-dns.com:853")?.ascii)
    }

    @Test
    fun `surrounding spaces are ignored`() {
        assertEquals("1a2b3c4d.d.adguard-dns.com", adGuardPrivateDnsHostname("  tls://1a2b3c4d.d.adguard-dns.com \n")?.ascii)
    }

    @Test
    fun `anything that Private DNS can't use gives no hostname`() {
        listOf(
            null,
            "",
            "   ",
            "tls://",
            "1a2b3c4d.d.adguard-dns.com",
            "https://d.adguard-dns.com/dns-query/1a2b3c4d",
            "quic://1a2b3c4d.d.adguard-dns.com",
            "tls://1a2b3c4d.d.adguard-dns.com/path",
            "tls://1a2b3c4d.d.adguard-dns.com?x=1",
            "tls://1a2b3c4d.d.adguard-dns.com#x",
            "tls://user@1a2b3c4d.d.adguard-dns.com",
            "tls://1a2b3c4d.d.adguard-dns.com:8853",
            "tls://1a2b3c4d.d.adguard-dns.com:",
            "tls://94.140.14.14",
            "tls://[2a10:50c0::ad1:ff]",
            "tls://not a host",
        ).forEach { address ->
            assertNull(address, adGuardPrivateDnsHostname(address))
        }
    }
}
