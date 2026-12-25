package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerPageDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.domain.adguard.AdGuardAnswerInput
import org.rafee_m.dnshub.domain.adguard.AdGuardBlockingAnswer

/**
 * The AdGuard settings registry and the write body (plan 2026-12-17-adguard-settings-foundation-and-security,
 * Task 1). AdGuard's settings `PUT` is partial, also inside nested objects (docs/API.md §3.5, live 2026-11-28), so a
 * body must carry the one changed field and nothing else: anything more would overwrite a value another screen or
 * the website changed meanwhile.
 */
class AdGuardServerSettingsTest {

    private fun fixtureSettings(): AdGuardServerSettingsSnapshot {
        val page = Gson().fromJson(adGuardFixture("official/dns_servers_v2.json"), AdGuardDnsServerPageDto::class.java)
        return requireNotNull(page.items?.first()?.settings).toSnapshot()
    }

    @Test
    fun `each Security row writes only its own field inside safebrowsing_settings`() {
        val expected = mapOf(
            AdGuardSettingRegistry.securityEnabled to """{"safebrowsing_settings":{"enabled":true}}""",
            AdGuardSettingRegistry.blockDangerousDomains to
                """{"safebrowsing_settings":{"block_dangerous_domains":true}}""",
            AdGuardSettingRegistry.blockNewlyRegisteredDomains to """{"safebrowsing_settings":{"block_nrd":true}}""",
            AdGuardSettingRegistry.typosquatting to
                """{"safebrowsing_settings":{"typosquatting_protection_enabled":true}}""",
            AdGuardSettingRegistry.homoglyph to """{"safebrowsing_settings":{"homoglyph_protection_enabled":true}}""",
        )
        assertEquals(expected.keys.toList(), AdGuardSettingRegistry.security)
        expected.forEach { (setting, json) ->
            assertEquals(setting.id.value, JsonParser.parseString(json), setting.body(true))
        }
    }

    @Test
    fun `a top-level row writes the field at the top, with the value given`() {
        val row = AdGuardBooleanSetting(AdGuardSettingId("ip_log"), section = null, field = "ip_log_enabled") {
            it.ipLogEnabled
        }

        assertEquals(JsonParser.parseString("""{"ip_log_enabled":false}"""), row.body(false))
    }

    @Test
    fun `reads the five Security values from AdGuard's settings`() {
        val values = AdGuardSettingRegistry.read(fixtureSettings())

        assertEquals(true, values[AdGuardSettingRegistry.securityEnabled.id])
        assertEquals(true, values[AdGuardSettingRegistry.blockDangerousDomains.id])
        assertEquals(false, values[AdGuardSettingRegistry.blockNewlyRegisteredDomains.id])
        assertEquals(false, values[AdGuardSettingRegistry.typosquatting.id])
        assertEquals(false, values[AdGuardSettingRegistry.homoglyph.id])
    }

    @Test
    fun `a section AdGuard didn't send reads as unknown, not as off`() {
        val values = AdGuardSettingRegistry.read(AdGuardDnsServerSettingsDto(protectionEnabled = true).toSnapshot())

        AdGuardSettingRegistry.security.forEach { assertNull(it.id.value, values[it.id]) }
    }

    @Test
    fun `what each row writes is what it reads back, for both values`() {
        // Guards the pair section+field against the reader lambda: a row that writes one field and reads another
        // would show a value that never changes.
        AdGuardSettingRegistry.all.forEach { setting ->
            listOf(true, false).forEach { value ->
                val echoed = Gson().fromJson(setting.body(value), AdGuardDnsServerSettingsDto::class.java).toSnapshot()
                assertEquals(setting.id.value, value, setting.read(echoed))
            }
        }
    }

    @Test
    fun `the User rules switch writes only user_rules_settings enabled and is a known row`() {
        val row = AdGuardSettingRegistry.userRulesEnabled

        assertEquals(JsonParser.parseString("""{"user_rules_settings":{"enabled":false}}"""), row.body(false))
        assertTrue(row in AdGuardSettingRegistry.all)
    }

    @Test
    fun `a server's protection is written at the top level and is a known row`() {
        val row = AdGuardSettingRegistry.serverProtection

        assertEquals(JsonParser.parseString("""{"protection_enabled":false}"""), row.body(false))
        assertTrue(row in AdGuardSettingRegistry.all)
    }

    @Test
    fun `the two Access switches write only their own field, are known rows, and read back`() {
        val rows = mapOf(AdGuardSettingRegistry.accessEnabled to "enabled", AdGuardSettingRegistry.blockKnownScanners to "block_known_scanners")

        assertEquals(rows.keys.toList(), AdGuardSettingRegistry.access)
        rows.forEach { (row, field) ->
            assertEquals(JsonParser.parseString("""{"access_settings":{"$field":false}}"""), row.body(false))
            assertTrue(row in AdGuardSettingRegistry.all)
        }
        val read = AdGuardServerSettingsSnapshot(access = AdGuardServerSettingsSnapshot.Access(enabled = false, blockKnownScanners = true))
        assertEquals(listOf(false, true), AdGuardSettingRegistry.access.map { it.read(read) })
    }

    @Test
    fun `the five Advanced switches write one field at the top level and are known rows, in the page's order`() {
        val expected = mapOf(
            AdGuardSettingRegistry.blockPrivateRelay to """{"block_private_relay":true}""",
            AdGuardSettingRegistry.blockFirefoxCanary to """{"block_firefox_canary":true}""",
            AdGuardSettingRegistry.blockChromePrefetch to """{"block_chrome_prefetch":true}""",
            AdGuardSettingRegistry.logIpAddresses to """{"ip_log_enabled":true}""",
            AdGuardSettingRegistry.autoConnectDevices to """{"auto_connect_devices_enabled":true}""",
        )
        assertEquals(expected.keys.toList(), AdGuardSettingRegistry.advanced)
        expected.forEach { (row, json) ->
            assertEquals(JsonParser.parseString(json), row.body(true))
            assertTrue(row in AdGuardSettingRegistry.all)
        }
    }

    @Test
    fun `the TTL is written as one number and shown in the settings read`() {
        val ttl = AdGuardSettingRegistry.blockTtl

        assertEquals("""{"block_ttl_seconds":60}""", ttl.body(60).toString())
        assertEquals(10, ttl.read(fixtureSettings()))
        assertEquals(fixtureSettings().copy(blockTtlSeconds = 60), ttl.change(fixtureSettings(), 60))
        assertNull(ttl.read(AdGuardServerSettingsSnapshot()))
    }

    @Test
    fun `the blocking answer is written whole, and an address left out isn't sent at all`() {
        val answer = AdGuardSettingRegistry.blockingAnswer
        fun body(mode: AdGuardBlockingMode) = answer.body(mode).toString()

        assertEquals("""{"blocking_mode_settings":{"blocking_mode":"REFUSED"}}""", body(AdGuardBlockingMode("REFUSED")))
        assertEquals(
            """{"blocking_mode_settings":{"blocking_mode":"CUSTOM_IP","ipv4_blocking_address":"203.0.113.9"}}""",
            body(AdGuardBlockingMode("CUSTOM_IP", ipv4 = "203.0.113.9")),
        )
        assertEquals(
            """{"blocking_mode_settings":{"blocking_mode":"CUSTOM_IP","ipv6_blocking_address":"2001:db8::9"}}""",
            body(AdGuardBlockingMode("CUSTOM_IP", ipv6 = "2001:db8::9")),
        )
        // The server's own answer, not the one inside safebrowsing_settings.
        val settings = AdGuardServerSettingsSnapshot(
            blockingMode = AdGuardBlockingMode("NXDOMAIN"),
            safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(blockingMode = AdGuardBlockingMode("NONE")),
        )
        assertEquals(AdGuardBlockingMode("NXDOMAIN"), answer.read(settings))
        assertEquals(settings.copy(blockingMode = AdGuardBlockingMode("REFUSED")), answer.change(settings, AdGuardBlockingMode("REFUSED")))
    }

    @Test
    fun `an answer from the dialog becomes AdGuard's mode and back`() {
        val modes = mapOf(
            AdGuardBlockingAnswer.ZeroIp to "NULL_IP",
            AdGuardBlockingAnswer.Refused to "REFUSED",
            AdGuardBlockingAnswer.NxDomain to "NXDOMAIN",
            AdGuardBlockingAnswer.CustomIp to "CUSTOM_IP",
        )
        assertEquals(AdGuardBlockingAnswer.entries.toSet(), modes.keys)
        modes.forEach { (answer, mode) ->
            assertEquals(AdGuardBlockingMode(mode, "1.2.3.4", null), AdGuardAnswerInput.Valid(answer, "1.2.3.4", null).toBlockingMode())
            assertEquals(answer, AdGuardBlockingMode(mode).answer)
        }
        assertNull(AdGuardBlockingMode("SOMETHING_NEW").answer)
        assertNull(AdGuardBlockingMode(null).answer)
    }

    @Test
    fun `every registry row has its own id`() {
        // Of every kind: a page knows by the id which of its rows is being saved.
        val ids = with(AdGuardSettingRegistry) { all.map { it.id } + lists.map { it.id } + values.map { it.id } }

        assertEquals(ids.distinct(), ids)
    }
}
