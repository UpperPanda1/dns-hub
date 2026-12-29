package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsChange.Entries
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsChange.Switched

/** AdGuard's settings file: is it one, what would it change, what has to be put right (plan 2026-12-29-adguard-server-actions, Task 2). */
class AdGuardSettingsFilesTest {

    // Unit tests run in the module's folder (app/). AdGuard's own export of 2026-12-29.
    private val text = File("src/test/resources/adguard/web/settings_export.json").readText()
    private fun json(edit: JsonObject.() -> Unit = {}) = (JsonParser.parseString(text) as JsonObject).apply(edit)
    private fun file(edit: JsonObject.() -> Unit = {}) = requireNotNull(AdGuardSettingsFile.of(json(edit)))
    private fun obj(text: String) = JsonParser.parseString(text) as JsonObject
    private fun read(text: String) = readSettingsFile(text.toByteArray())

    private val current = file()
    private fun complete(text: String, known: AdGuardKnownIds? = null) = requireNotNull(completeSettingsFile(current, obj(text), known))
    private fun changes(text: String) = settingsChanges(current, complete(text).file)

    @Test
    fun `the export is read like every other answer about a server`() {
        val settings = current.settings
        assertEquals(true, settings.protectionEnabled)
        assertEquals("every switch is found in the file", emptyList<AdGuardSettingId>(), AdGuardSettingRegistry.all.filter { it.read(settings) == null }.map { it.id })
        assertEquals(listOf("||example.org^", "!rule||example.net^", "! a note", "@@||adguard-dns.io^"), settings.userRules?.rules)
        assertEquals(listOf(AdGuardListEntry("adguard_dns_filter", true)), settings.filterLists?.lists)
        assertEquals(listOf("192.0.2.10"), settings.access?.allowedClients)
        assertEquals(listOf("AS64500"), settings.access?.blockedClients)
        assertEquals(listOf("refused.example.com"), settings.access?.blockedDomainRules)
        assertEquals(AdGuardBlockingMode("REFUSED"), settings.blockingMode)
        assertEquals(60, settings.blockTtlSeconds)
        assertEquals(2, settings.parental?.schedule?.single()?.pauses?.size)
        assertEquals(setOf("gambling"), settings.parental?.blockedCategories?.filter { it.enabled }?.map { it.id }?.toSet())
        assertEquals("not named means not blocked", false, settings.parental?.blockedCategories?.first { it.id == "software" }?.enabled)
        assertEquals(Instant.parse("2026-12-29T00:36:15.130Z"), current.created)
        assertFalse("example" in current.toString())
    }

    @Test
    fun `only a file with AdGuard's settings is one`() {
        assertNotNull(read(text))
        assertNotNull("a byte order mark does no harm", read("\uFEFF$text"))
        assertNotNull(read("""{"user_rules":[]}"""))
        for (other in listOf("", "hello", "||ads.example^\n||b.example^", "<html></html>", "[]", "null", "{}", """{"version":"v1.1"}""", """{"theme":"dark"}""", text.take(300))) {
            assertNull(other.take(20), read(other))
        }
        assertNull(readSettingsFile(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 1)))
    }

    @Test
    fun `what a file doesn't mention stays as it is, switches above all`() {
        val whole = complete("""{"user_rules":["||only.example^"]}""")
        assertEquals("every field AdGuard has is sent", current.json.keySet(), whole.file.json.keySet())
        assertEquals(listOf(Entries(AdGuardSettingsPart.UserRules, 2, 1)), settingsChanges(current, whole.file))
        assertEquals(emptyMap<AdGuardLeftOut, Int>(), whole.leftOut)
        assertTrue("an empty value says nothing either", changes("""{"protection_enabled":null,"user_rules":null,"block_ttl_seconds":null}""").isEmpty())
        assertEquals(listOf(Switched(AdGuardSettingRegistry.serverProtection, false)), changes("""{"protection_enabled":false}"""))
    }

    @Test
    fun `a file of the same server changes nothing`() {
        assertTrue(settingsChanges(current, requireNotNull(completeSettingsFile(current, json(), null)).file).isEmpty())
        val later = file {
            addProperty("time_created", "2027-01-01T00:00:00Z")
            addProperty("version", "v1.2")
            getAsJsonArray("user_rules").add("")
            getAsJsonArray("blocked_services").add(obj("""{"id":"netflix","enabled":false}"""))
        }
        assertTrue("when it was written, an empty last line and what is off don't count", settingsChanges(current, later).isEmpty())
    }

    @Test
    fun `an answer brings its addresses, or takes them away`() {
        val custom = file {
            addProperty("blocking_mode", "CUSTOM_IP")
            addProperty("ipv4_blocking_address", "192.0.2.1")
            addProperty("ipv6_blocking_address", "2001:db8::1")
        }
        fun over(text: String) = requireNotNull(completeSettingsFile(custom, obj(text), null)).file
        assertTrue("not mentioned", settingsChanges(custom, over("""{"user_rules_enabled":true}""")).isEmpty())
        assertEquals(AdGuardBlockingMode("CUSTOM_IP", "192.0.2.7"), over("""{"blocking_mode":"CUSTOM_IP","ipv4_blocking_address":"192.0.2.7"}""").settings.blockingMode)
        val zero = over("""{"blocking_mode":"NULL_IP"}""")
        assertEquals(listOf(AdGuardSettingsChange.Answer(AdGuardBlockingMode("NULL_IP"))), settingsChanges(custom, zero))
        assertEquals(JsonNull.INSTANCE, zero.json.get("ipv4_blocking_address"))
        assertEquals("an address without an answer means nothing", custom.settings.blockingMode, over("""{"ipv4_blocking_address":"192.0.2.9"}""").settings.blockingMode)
    }

    @Test
    fun `a value of another kind means the file is damaged`() {
        for (bad in listOf("""{"user_rules":"||x^"}""", """{"protection_enabled":"yes"}""", """{"block_ttl_seconds":"many"}""", """{"filter_list":{}}""", """{"protection_enabled":1}""")) {
            assertNull(bad, completeSettingsFile(current, obj(bad), null))
        }
    }

    @Test
    fun `entries AdGuard doesn't know are left out and counted`() {
        val file = obj(
            """{"filter_list":[{"filter_id":"adguard_dns_filter","enabled":true},{"filter_id":"hagezi","enabled":true},{"filter_id":"custom_9","enabled":true}],
                "blocked_services":[{"id":"netflix","enabled":true},{"id":"gone","enabled":true}],
                "blocked_filtering_categories":[{"id":"news","enabled":true},{"id":"odd","enabled":true},{"enabled":true}],"theme":"dark","more":1}""",
        )
        assertTrue(needsKnownIds(current, file))
        val whole = requireNotNull(completeSettingsFile(current, file, AdGuardKnownIds(setOf("hagezi"), setOf("netflix"), setOf("news"))))
        assertEquals(
            mapOf(AdGuardLeftOut.Blocklists to 1, AdGuardLeftOut.Services to 1, AdGuardLeftOut.Categories to 2, AdGuardLeftOut.Settings to 2),
            whole.leftOut,
        )
        assertEquals("""[{"filter_id":"adguard_dns_filter","enabled":true},{"filter_id":"hagezi","enabled":true}]""", whole.file.json.get("filter_list").toString())
        assertEquals("""[{"id":"news","enabled":true}]""", whole.file.json.get("blocked_filtering_categories").toString())
        assertFalse(whole.file.json.has("theme"))
    }

    @Test
    fun `nothing has to be looked up for what the server has already`() {
        assertFalse(needsKnownIds(current, json()))
        assertFalse(needsKnownIds(current, obj("""{"user_rules":["||x^"]}""")))
        assertTrue(needsKnownIds(current, obj("""{"blocked_filtering_categories":[{"id":"news","enabled":true}]}""")))
    }

    @Test
    fun `a setting AdGuard adds later goes along`() {
        val newer = file { addProperty("block_moon", true) }
        val file = json { addProperty("block_moon", false) }
        val whole = requireNotNull(completeSettingsFile(newer, file, null))
        assertEquals(listOf(AdGuardSettingsChange.Other), settingsChanges(newer, whole.file))
        assertFalse(whole.file.json.get("block_moon").asBoolean)
    }

    @Test
    fun `each part that changes has its line`() {
        assertEquals(
            listOf(
                Switched(AdGuardSettingRegistry.parentalEnabled, false),
                Switched(AdGuardSettingRegistry.blockPrivateRelay, true),
                Entries(AdGuardSettingsPart.Blocklists, 1, 0),
                Entries(AdGuardSettingsPart.Services, 1, 0),
                Entries(AdGuardSettingsPart.Categories, 1, 0),
                Entries(AdGuardSettingsPart.AccessEntries, 3, 3),
                Entries(AdGuardSettingsPart.Pauses, 2, 0),
                AdGuardSettingsChange.Ttl(10),
            ),
            changes(
                """{"parental_enabled":false,"block_private_relay":true,"filter_list":[{"filter_id":"adguard_dns_filter","enabled":false}],"blocked_services":[],
                    "blocked_filtering_categories":[],"blocked_clients":["AS64501"],"screen_time_schedule":{"daily_schedule":[]},"block_ttl_seconds":10}""",
            ),
        )
    }

    @Test
    fun `a schedule the app can't read whole still counts when it differs`() {
        val odd = """{"screen_time_schedule":{"daily_schedule":[{"day_of_week":"SOMEDAY","periods":[]}]}}"""
        assertTrue(AdGuardSettingsChange.Other in changes(odd))
        val whole = complete(odd).file
        assertTrue(settingsChanges(whole, whole).isEmpty())
    }

    @Test
    fun `an Access entry that would freeze the server is found, in both lists`() {
        assertNull(current.stoppingEntry())
        assertEquals("AS4200000000", complete("""{"blocked_clients":["AS64500","AS4200000000"]}""").file.stoppingEntry())
        assertEquals("AS4200000000", complete("""{"allowed_clients":["AS4200000000"]}""").file.stoppingEntry())
    }

    @Test
    fun `what can lock out is read with whether it is in force`() {
        fun lists(text: String) = requireNotNull(requireNotNull(AdGuardSettingsFile.of(obj(text).also { o -> json().entrySet().forEach { if (!o.has(it.key)) o.add(it.key, it.value) } })).guarded())
        val own = """"filter_list":[{"filter_id":"custom_1","enabled":true},{"filter_id":"custom_2","enabled":false},{"filter_id":"a","enabled":true}]"""
        assertEquals(setOf("custom_1"), lists("{$own}").ownLists)
        assertEquals("the page is off", emptySet<String>(), lists("""{$own,"filter_lists_enabled":false}""").ownLists)
        assertFalse(lists("""{"protection_enabled":false}""").protectionOn)
        assertEquals(true, lists("""{"blocked_filtering_categories":[{"id":"software","enabled":true}]}""").gate.softwareBlocked)
        assertEquals(false, lists("{}").gate.softwareBlocked)
    }

    @Test
    fun `a reset takes away what a new server doesn't have`() {
        assertEquals(
            listOf(
                Entries(AdGuardSettingsPart.UserRules, 2, 0), Entries(AdGuardSettingsPart.Services, 1, 0), Entries(AdGuardSettingsPart.Categories, 1, 0),
                Entries(AdGuardSettingsPart.AccessEntries, 3, 0), Entries(AdGuardSettingsPart.Pauses, 2, 0),
            ),
            resetLosses(current),
        )
        val fresh = file { listOf("user_rules", "blocked_services", "blocked_filtering_categories", "allowed_clients", "blocked_clients", "blocked_domain_rules").forEach { add(it, JsonArray()) }; add("screen_time_schedule", obj("""{"daily_schedule":[]}""")) }
        assertTrue(resetLosses(fresh).isEmpty())
    }

    @Test
    fun `other rules go into both, what is sent and what is shown`() {
        val changed = current.withUserRules(listOf("||a^"))
        assertEquals("""["||a^"]""", changed.json.get("user_rules").toString())
        assertEquals(listOf("||a^"), changed.settings.userRules?.rules)
        assertEquals("the file before stays", 4, current.json.getAsJsonArray("user_rules").size())
        assertTrue("\"ipv4_blocking_address\":null" in current.content())
    }
}
