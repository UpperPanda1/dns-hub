package org.rafee_m.dnshub.ui.screens.adguard

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames

/** The plain functions behind the Logs tab's words (plan 2026-12-23-adguard-logs, Task 6). */
class AdGuardLogTextTest {

    @Test
    fun `countries are named in the app's language, other codes are no country`() {
        assertEquals("Germany", countryName("DE", Locale.ENGLISH))
        assertEquals("Deutschland", countryName("de", Locale.GERMAN))
        listOf("UNKNOWN_COUNTRY", "", "A1", "1", "ÄÖ").forEach { assertNull(it, countryName(it, Locale.ENGLISH)) }
    }

    @Test
    fun `encrypted, plain and unknown protocols are told apart`() {
        assertEquals("DNS-over-TLS", securedProtocol("DOT"))
        assertEquals("DNSCrypt", securedProtocol("DNSCRYPT_UDP"))
        listOf("DNS", "PLAIN_TCP", "PLAIN_UDP").forEach {
            assertNull(securedProtocol(it))
            assertTrue(isPlainProtocol(it))
        }
        listOf("SOMETHING_NEW", null).forEach {
            assertNull(securedProtocol(it))
            assertFalse("never claimed to be unencrypted", isPlainProtocol(it))
        }
    }

    @Test
    fun `a device is shown by its name, else by its id`() {
        val entry = AdGuardLogEntry(timeMillis = 1, domain = "a.com", deviceId = "d1")
        assertEquals("d1", logDevice(entry, AdGuardLogNames()))
        assertEquals("Pixel", logDevice(entry, AdGuardLogNames(devices = mapOf("d1" to "Pixel"))))
        assertEquals("Now", logDevice(entry.copy(deviceName = "Now"), AdGuardLogNames(devices = mapOf("d1" to "Pixel"))))
        assertNull(logDevice(entry.copy(deviceId = null), AdGuardLogNames()))
    }

    @Test
    fun `the badge ignores www`() {
        assertEquals("example.com", logBadgeName("www.example.com"))
        assertEquals("wwwhat.com", logBadgeName("wwwhat.com"))
        assertEquals("www.", logBadgeName("www."))
    }
}
