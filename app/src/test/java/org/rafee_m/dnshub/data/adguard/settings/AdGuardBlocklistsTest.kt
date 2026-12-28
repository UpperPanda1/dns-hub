package org.rafee_m.dnshub.data.adguard.settings

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The blocklist catalog read, the Blocklists switch row and the blocklist edits (plan 2026-12-18-adguard-blocklists,
 * Task 2). The catalog fixture is AdGuard's live answer of 2026-12-18 (throwaway account; no personal data in it),
 * cut to three lists.
 */
class AdGuardBlocklistsTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdGuardApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private val liveCatalog = """
        {"items":[
          {"filter_id":"adguard_dns_filter","type":"INTERNAL","name":"AdGuard DNS filter",
           "description":"List composed of several filters","rules_count":207344,"time_updated":"2026-12-18T16:10:58Z",
           "internal":{"tags":["purpose:general"],"categories":[{"category":"GENERAL","value":null,
             "description":"Lists that block tracking and advertising on most of the devices."}],
             "download_url":"https://filters.adtidy.org/dns/filter_1.txt",
             "homepage_url":"https://github.com/AdguardTeam/AdGuardSDNSFilter",
             "source_url":"https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"},"custom":null},
          {"filter_id":"hagezi_ultimate","type":"INTERNAL","name":"HaGeZi's Ultimate Blocklist","description":"Strict",
           "rules_count":300000,"time_updated":"2026-12-17T10:00:00Z",
           "internal":{"tags":["purpose:general","problematic"],"categories":[{"category":"GENERAL","description":"x"}]}},
          {"filter_id":"pl_list","type":"INTERNAL","name":"Polish filter","rules_count":10,
           "internal":{"tags":["lang:pl"],"categories":[{"category":"REGIONAL","value":"pl","description":"y"}]}}
        ]}
    """.trimIndent()

    private fun catalog(body: String): List<AdGuardBlocklist> = runCatalog(body).let { (it as ApiResult.Success).value }

    private fun runCatalog(body: String, code: Int = 200): ApiResult<List<AdGuardBlocklist>> {
        enqueue(body, code)
        var result: ApiResult<List<AdGuardBlocklist>>? = null
        runTest { result = api.blocklistCatalog() }
        return requireNotNull(result)
    }

    // --- the catalog read ---

    @Test
    fun `reads the catalog from the v2 filter lists`() {
        catalog(liveCatalog)

        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
        assertEquals("GET", request.method)
        assertEquals("/oapi/v2/filter_lists", request.path)
    }

    @Test
    fun `maps a built-in list with its count, update time and category`() {
        val list = catalog(liveCatalog).first()

        assertEquals("adguard_dns_filter", list.id)
        assertEquals("AdGuard DNS filter", list.name)
        assertEquals("List composed of several filters", list.description)
        assertEquals(207_344L, list.rulesCount)
        assertEquals(java.time.Instant.parse("2026-12-18T16:10:58Z").toEpochMilli(), list.updatedAtMillis)
        assertEquals(AdGuardBlocklistCategory.General, list.category)
        assertFalse(list.custom)
        assertFalse(list.problematic)
    }

    @Test
    fun `a list tagged problematic says so`() {
        assertTrue(catalog(liveCatalog).single { it.id == "hagezi_ultimate" }.problematic)
    }

    @Test
    fun `a list without a time or description keeps them unknown`() {
        val list = catalog(liveCatalog).single { it.id == "pl_list" }

        assertNull(list.updatedAtMillis)
        assertNull(list.description)
        assertEquals(AdGuardBlocklistCategory.Regional, list.category)
    }

    @Test
    fun `an unknown category or an unreadable time doesn't drop the list`() {
        val list = catalog(
            """{"items":[{"filter_id":"x","type":"INTERNAL","name":"X","time_updated":"yesterday",
               "internal":{"categories":[{"category":"NEW_KIND"}]}}]}""",
        ).single()

        assertEquals(AdGuardBlocklistCategory.Other, list.category)
        assertNull(list.updatedAtMillis)
    }

    @Test
    fun `a custom list is marked custom`() {
        val list = catalog(
            """{"items":[{"filter_id":"custom_1","type":"CUSTOM","name":"Mine","custom":{"sync_status":"NORMAL"}}]}""",
        ).single()

        assertTrue(list.custom)
    }

    @Test
    fun `an entry without id or name is left out, the rest kept in order`() {
        val lists = catalog(
            """{"items":[{"name":"no id"},{"filter_id":"a","name":"A"},{"filter_id":"no_name"},null,
               {"filter_id":"b","name":"B"}]}""",
        )

        assertEquals(listOf("a", "b"), lists.map { it.id })
    }

    @Test
    fun `an answer without items is a serialization failure, not an empty catalog`() {
        assertTrue(runCatalog("{}") is ApiResult.SerializationFailure)
    }

    @Test
    fun `a server error stays a server failure`() {
        assertTrue(runCatalog("", code = 500) is ApiResult.ServerFailure)
    }

    @Test
    fun `malformed JSON is a serialization failure`() {
        assertTrue(runCatalog("{items:[") is ApiResult.SerializationFailure)
    }

    // --- the Blocklists switch ---

    @Test
    fun `the Blocklists switch writes only filter_lists_settings enabled`() {
        assertEquals(
            """{"filter_lists_settings":{"enabled":false}}""",
            AdGuardSettingRegistry.filterListsEnabled.body(false).toString(),
        )
        assertEquals(listOf(AdGuardSettingRegistry.filterListsEnabled), AdGuardSettingRegistry.blocklists)
        assertTrue(AdGuardSettingRegistry.filterListsEnabled in AdGuardSettingRegistry.all)
    }

    @Test
    fun `the Blocklists switch reads filter_lists_settings enabled`() {
        val snapshot = AdGuardServerSettingsSnapshot(
            filterLists = AdGuardServerSettingsSnapshot.FilterLists(enabled = false, lists = emptyList()),
        )

        assertEquals(false, AdGuardSettingRegistry.filterListsEnabled.read(snapshot))
        assertNull(AdGuardSettingRegistry.filterListsEnabled.read(AdGuardServerSettingsSnapshot()))
    }

    // --- the edits ---

    private val stored = listOf(
        AdGuardListEntry("adguard_dns_filter", true),
        AdGuardListEntry("custom_7", true),
        AdGuardListEntry("pl_list", false),
    )

    @Test
    fun `switching a list changes only that entry, in place`() {
        assertEquals(
            listOf(
                AdGuardListEntry("adguard_dns_filter", true),
                AdGuardListEntry("custom_7", true),
                AdGuardListEntry("pl_list", true),
            ),
            AdGuardBlocklistEdits.setEnabled("pl_list", true)(stored),
        )
    }

    @Test
    fun `switching a list that is no longer there refuses`() {
        assertNull(AdGuardBlocklistEdits.setEnabled("gone", true)(stored))
    }

    @Test
    fun `adding appends the list switched on, as the website does`() {
        assertEquals(stored + AdGuardListEntry("hagezi_ultimate", true), AdGuardBlocklistEdits.add("hagezi_ultimate")(stored))
    }

    @Test
    fun `adding a list that is already there changes nothing, even when it is off`() {
        assertEquals(stored, AdGuardBlocklistEdits.add("pl_list")(stored))
    }

    @Test
    fun `removing leaves the list out and keeps the others in order`() {
        assertEquals(
            listOf(AdGuardListEntry("adguard_dns_filter", true), AdGuardListEntry("custom_7", true)),
            AdGuardBlocklistEdits.remove("pl_list")(stored),
        )
    }

    @Test
    fun `removing a list that is already gone changes nothing`() {
        assertEquals(stored, AdGuardBlocklistEdits.remove("gone")(stored))
    }

    // --- the account's own lists (AdGuard's answer of 2026-12-27, addresses replaced) ---

    private fun customList(id: String, availability: String?, sync: String?) =
        """{"filter_id":"$id","type":"CUSTOM","name":"Mine $id","description":null,"rules_count":2,"time_updated":"2026-12-27T21:02:11.512Z",
            "internal":null,"custom":{"source":{"source_url":"https://***@example.org/$id.txt"},
            "sync_status":${sync?.let { "\"$it\"" }},"availability_status":${availability?.let { "\"$it\"" }}}}"""

    @Test
    fun `an own list says whether it works`() {
        val expected = mapOf(
            ("AVAILABLE" to "NORMAL") to AdGuardCustomListState.Working,
            ("AVAILABLE" to "FAILING") to AdGuardCustomListState.Outdated,
            ("NOT_READY" to "NORMAL") to AdGuardCustomListState.Checking,
            ("OVER_LIMIT" to "NORMAL") to AdGuardCustomListState.OverLimit,
            ("OVER_LIMIT" to "FAILING") to AdGuardCustomListState.OverLimit,
            ("AVAILABLE" to "TOO_LARGE") to AdGuardCustomListState.TooLarge,
            ("AVAILABLE" to "DISABLED") to AdGuardCustomListState.Broken,
            ("AVAILABLE" to "SOMETHING_NEW") to AdGuardCustomListState.Unknown,
            ("SOMETHING_NEW" to "NORMAL") to AdGuardCustomListState.Unknown,
            (null to null) to AdGuardCustomListState.Unknown,
        )
        val lists = catalog(
            """{"items":[${expected.keys.withIndex().joinToString(",") { (i, status) -> customList("custom_$i", status.first, status.second) }}]}""",
        )

        assertEquals(expected.values.toList(), lists.map { it.customState })
        assertTrue(lists.all { it.custom })
    }

    @Test
    fun `only a list that surely works filters, and only one that surely doesn't filters nothing`() {
        val filters = AdGuardCustomListState.entries.associateWith { it.filters }

        assertEquals(setOf(AdGuardCustomListState.Working, AdGuardCustomListState.Outdated), filters.filterValues { it == true }.keys)
        assertEquals(setOf(AdGuardCustomListState.Checking, AdGuardCustomListState.Unknown), filters.filterValues { it == null }.keys)
    }

    @Test
    fun `AdGuard's lists have no such state`() {
        assertEquals(listOf(null, null, null), catalog(liveCatalog).map { it.customState })
    }

    @Test
    fun `an own list the server doesn't have yet is added, one it has is switched in place`() {
        val lists = listOf(AdGuardListEntry("custom_1", false), AdGuardListEntry("dns", true))

        assertEquals(
            listOf(AdGuardListEntry("custom_1", true), AdGuardListEntry("dns", true)),
            AdGuardBlocklistEdits.setCustomEnabled("custom_1", true)(lists),
        )
        assertEquals(lists + AdGuardListEntry("custom_2", true), AdGuardBlocklistEdits.setCustomEnabled("custom_2", true)(lists))
        assertEquals("off already", lists, AdGuardBlocklistEdits.setCustomEnabled("custom_2", false)(lists))
    }

    @Test
    fun `homepage, source and number come along, a masked login stays masked`() {
        val dns = catalog(liveCatalog).first()
        assertEquals("https://github.com/AdguardTeam/AdGuardSDNSFilter", dns.homepage)
        assertEquals("https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt", dns.source)
        assertEquals(1, dns.number)

        val mine = catalog("""{"items":[${customList("custom_7", "AVAILABLE", "NORMAL")}]}""").single()
        assertEquals("https://***@example.org/custom_7.txt", mine.source)
        assertNull(mine.homepage)
        assertNull(mine.number)
    }
}
