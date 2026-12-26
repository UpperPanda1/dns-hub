package org.rafee_m.dnshub.data.adguard.logs

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.plusLogEntries
import org.rafee_m.dnshub.domain.adguard.query
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * One page of the query log from the website's call and from the official one (plan 2026-12-23-adguard-logs, Task 3).
 * The two fixtures hold the same 14 requests, one per filtering reason seen live on 2026-12-23.
 */
class AdGuardLogReadsTest {

    private lateinit var server: MockWebServer
    private lateinit var official: AdGuardApi
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        official = retrofit.create(AdGuardApi::class.java)
        web = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun enqueue(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private fun taken(): String = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
        .let { "${it.method} ${it.path}" }

    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value

    private suspend fun page(origin: AdGuardLogOrigin, filter: AdGuardLogFilter = AdGuardLogFilter(), cursor: String? = null) =
        filter.query("s1", nowMillis = 9_000).let { query ->
            when (origin) {
                AdGuardLogOrigin.Website -> web.logPage(query, cursor)
                AdGuardLogOrigin.Official -> official.logPage(query, cursor)
            }
        }

    private val blocked = AdGuardLogFilter(status = AdGuardLogResult.Blocked)

    private fun fixture(origin: AdGuardLogOrigin) = adGuardFixture(
        when (origin) {
            AdGuardLogOrigin.Website -> "web/query_log_scrollable.json"
            AdGuardLogOrigin.Official -> "official/query_log_reasons.json"
        },
    )

    // --- requests ---

    @Test
    fun `the website's log is asked for the server only, without a period`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        page(AdGuardLogOrigin.Website)
        assertEquals("GET /api/v1/query_log/scrollable?dns_servers=s1&limit=100", taken())
    }

    @Test
    fun `the official log is asked for the longest period`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Official))
        page(AdGuardLogOrigin.Official)
        assertEquals("GET /oapi/v1/query_log?timespan=LAST_DAYS_90&dns_servers=s1&limit=100", taken())
    }

    @Test
    fun `a device's protocol is that of its newest request`() = runTest {
        enqueue("""{"items":[{"dns_proto_type":"DOT","time_millis":5}],"pages":[]}""")
        enqueue("""{"items":[],"pages":[]}""")
        enqueue("""{"items":[{"time_millis":5}]}""")

        assertEquals("DOT", official.lastProtocol("d1").value())
        assertEquals("GET /oapi/v1/query_log?timespan=LAST_DAYS_90&devices=d1&limit=1", taken())
        assertNull("no request yet", official.lastProtocol("d1").value())
        assertNull(official.lastProtocol("d1").value())
    }

    @Test
    fun `a protocol that can't be read is a failure, not none`() = runTest {
        enqueue("", code = 401)
        enqueue("", code = 403)
        enqueue("{}")
        enqueue("not json")

        assertEquals(401, (official.lastProtocol("d1") as ApiResult.ServerFailure).status)
        assertEquals(403, (official.lastProtocol("d1") as ApiResult.ServerFailure).status)
        repeat(2) { assertTrue(official.lastProtocol("d1") is ApiResult.SerializationFailure) }
        server.shutdown()
        assertTrue(official.lastProtocol("d1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `an older page keeps the period and the filter beside the cursor`() = runTest {
        val statuses = "statuses=REQUEST_BLOCKED&statuses=RESPONSE_BLOCKED&statuses=MODIFIED"
        AdGuardLogOrigin.entries.forEach { enqueue(fixture(it)) }

        page(AdGuardLogOrigin.Website, blocked, "older")
        assertEquals("GET /api/v1/query_log/scrollable?dns_servers=s1&$statuses&cursor=older&limit=100", taken())
        page(AdGuardLogOrigin.Official, blocked, "1:2:2")
        assertEquals("GET /oapi/v1/query_log?timespan=LAST_DAYS_90&dns_servers=s1&$statuses&limit=100&cursor=1%3A2%3A2", taken())
    }

    private val everything = AdGuardLogFilter(
        search = "goo",
        servers = AdGuardLogServers.Some(mapOf("s2" to "Kids", "s3" to "Work")),
        devices = mapOf("d1" to "Pixel"),
        countries = setOf("US", "QN"),
        contents = setOf(AdGuardLogContent.Ads, AdGuardLogContent.Cdn),
    )

    @Test
    fun `every filter is sent, to each log by its own names`() = runTest {
        AdGuardLogOrigin.entries.forEach { enqueue(fixture(it)) }
        val webOnly = everything.copy(companies = mapOf("google" to "Google"), categories = setOf(AdGuardParentalCategory.Dating))

        page(AdGuardLogOrigin.Website, webOnly)
        assertEquals(
            "GET /api/v1/query_log/scrollable?dns_servers=s2&dns_servers=s3&devices=d1&countries=US&countries=QN&companies=google" +
                "&categories=ADS&categories=CDN&parental_filtering_categories=dating&search=goo&limit=100",
            taken(),
        )
        page(AdGuardLogOrigin.Official, everything)
        assertEquals(
            "GET /oapi/v1/query_log?timespan=LAST_DAYS_90&dns_servers=s2&dns_servers=s3&devices=d1&countries=US&countries=QN" +
                "&categories=ADS&categories=CDN&search=goo&limit=100",
            taken(),
        )
    }

    @Test
    fun `a filter only the website knows is never sent to the official log`() = runTest {
        // It ignores a parental category without a word and answers with every request [live 2026-12-23].
        listOf(
            AdGuardLogFilter(categories = setOf(AdGuardParentalCategory.Dating)),
            AdGuardLogFilter(companies = mapOf("google" to "Google")),
        ).forEach { filter ->
            assertTrue(page(AdGuardLogOrigin.Official, filter) is ApiResult.SerializationFailure)
        }
        assertEquals("nothing was asked", 0, server.requestCount)
    }

    @Test
    fun `all servers means no server parameter`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        page(AdGuardLogOrigin.Website, AdGuardLogFilter(servers = AdGuardLogServers.All))
        assertEquals("GET /api/v1/query_log/scrollable?limit=100", taken())
    }

    @Test
    fun `each status asks for its values, and what turns out different is dropped`() = runTest {
        val expected = mapOf(
            AdGuardLogResult.Processed to ("statuses=NONE&statuses=UNKNOWN" to 6),
            AdGuardLogResult.Unblocked to ("statuses=REQUEST_ALLOWED&statuses=RESPONSE_ALLOWED" to 1),
            // The fixture's adult site is MODIFIED too, but counts as blocked.
            AdGuardLogResult.Modified to ("statuses=MODIFIED" to 3),
            AdGuardLogResult.Blocked to ("statuses=REQUEST_BLOCKED&statuses=RESPONSE_BLOCKED&statuses=MODIFIED" to 4),
        )
        expected.forEach { (status, answer) ->
            enqueue(fixture(AdGuardLogOrigin.Website))
            val page = page(AdGuardLogOrigin.Website, AdGuardLogFilter(status = status)).value()
            assertEquals("GET /api/v1/query_log/scrollable?dns_servers=s1&${answer.first}&limit=100", taken())
            assertEquals(status.name, answer.second, page.entries.size)
            assertTrue(page.entries.all { it.result == status })
        }
    }

    @Test
    fun `a period goes to the website as chosen, to the official log always with both ends`() = runTest {
        fun times(path: String) = path.substringAfter('?').split('&').filter { "time" in it }
        val cases = listOf(
            AdGuardLogPeriod.Between(10, 20) to (listOf("time_from_millis=10", "time_to_millis=20") to listOf("time_from_millis=10", "time_to_millis=20")),
            // 9000 is when the list was started; 400 without it [live 2026-12-23].
            AdGuardLogPeriod.Between(10, null) to (listOf("time_from_millis=10") to listOf("time_from_millis=10", "time_to_millis=9000")),
            AdGuardLogPeriod.Between(null, 20) to (listOf("time_to_millis=20") to listOf("time_from_millis=0", "time_to_millis=20")),
        )
        cases.forEach { (period, expected) ->
            AdGuardLogOrigin.entries.forEach { enqueue(fixture(it)) }
            page(AdGuardLogOrigin.Website, AdGuardLogFilter(period = period))
            assertEquals(expected.first, times(taken()))
            page(AdGuardLogOrigin.Official, AdGuardLogFilter(period = period))
            assertEquals(expected.second, times(taken()))
        }
    }

    // --- new requests ---

    private suspend fun newer(filter: AdGuardLogFilter = AdGuardLogFilter()) = web.newerLogEntries(filter.query("s1", 9_000), "n1")

    @Test
    fun `new requests are asked with the filters and without the period`() = runTest {
        enqueue("""{"items":[{"time_millis":7,"request":{"domain":"b.com"}}],"newer_data_cursor":"n2","has_newer_data":true}""")
        val update = newer(everything.copy(period = AdGuardLogPeriod.Between(10, null))).value()

        assertEquals(
            "GET /api/v1/query_log/scrollable/update?cursor=n1&dns_servers=s2&dns_servers=s3&devices=d1&countries=US&countries=QN" +
                "&categories=ADS&categories=CDN&search=goo&limit=100",
            taken(),
        )
        assertEquals(listOf("b.com"), update.entries.map { it.domain })
        assertEquals("n2", update.cursor)
        assertTrue(update.hasMore)
    }

    @Test
    fun `nothing new keeps the cursor, and one that doesn't move ends the asking`() = runTest {
        enqueue("""{"items":[],"has_newer_data":false}""")
        assertEquals(AdGuardLogUpdate(emptyList(), "n1", hasMore = false), newer().value())
        enqueue("""{"items":[],"newer_data_cursor":"n1","has_newer_data":true}""")
        assertEquals("or it would ask forever", false, newer().value().hasMore)
        enqueue("{}")
        assertTrue(newer() is ApiResult.SerializationFailure)
        enqueue("", 429)
        assertEquals(429, (newer() as ApiResult.ServerFailure).status)
    }

    @Test
    fun `new requests are filtered by status like a page`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        assertEquals(4, newer(blocked).value().entries.size)
    }

    @Test
    fun `a page says where new requests start, the official log doesn't`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        assertEquals("eyJuZXdlciI6MX0", page(AdGuardLogOrigin.Website).value().newerCursor)
        enqueue(fixture(AdGuardLogOrigin.Official))
        assertNull(page(AdGuardLogOrigin.Official).value().newerCursor)
    }

    // --- mapping ---

    @Test
    fun `reads what happened and why, the same from both logs`() = runTest {
        val expected = listOf(
            AdGuardLogResult.Processed to null,
            AdGuardLogResult.Processed to null,
            AdGuardLogResult.Processed to null,
            AdGuardLogResult.Blocked to AdGuardLogSource.Blocklist,
            AdGuardLogResult.Blocked to AdGuardLogSource.Adult,
            AdGuardLogResult.Modified to AdGuardLogSource.SafeSearch,
            AdGuardLogResult.Unblocked to AdGuardLogSource.UserRule,
            AdGuardLogResult.Blocked to AdGuardLogSource.Service,
            AdGuardLogResult.Modified to AdGuardLogSource.YouTube,
            AdGuardLogResult.Processed to null,
            AdGuardLogResult.Modified to AdGuardLogSource.UserRule,
            AdGuardLogResult.Processed to null,
            AdGuardLogResult.Blocked to AdGuardLogSource.UserRule,
            AdGuardLogResult.Processed to null,
        )
        AdGuardLogOrigin.entries.forEach { origin ->
            enqueue(fixture(origin))
            assertEquals(origin.name, expected, page(origin).value().entries.map { it.result to it.source })
        }
    }

    @Test
    fun `both logs give the same entries but for what only the website has`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        val fromWeb = page(AdGuardLogOrigin.Website).value().entries
        enqueue(fixture(AdGuardLogOrigin.Official))
        val fromApi = page(AdGuardLogOrigin.Official).value().entries

        fun AdGuardLogEntry.common() = copy(id = null, deviceName = null, serverName = null, company = null)
        assertEquals(fromApi.map { it.common() }, fromWeb.map { it.common() })
        assertTrue("every website row has an id", fromWeb.all { it.id != null })
        fun rows(entries: List<AdGuardLogEntry>) = emptyList<AdGuardLogRow>().plusLogEntries(entries).map { it.entries.size }
        assertEquals(rows(fromApi), rows(fromWeb))
    }

    @Test
    fun `reads every detail of a blocked request`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        val entry = page(AdGuardLogOrigin.Website).value().entries[3]

        assertEquals("1798002183316_503", entry.id)
        assertEquals(1798002183316, entry.timeMillis)
        assertEquals("ads.example.org", entry.domain)
        assertEquals("d1e2f3a4", entry.deviceId)
        assertEquals("Android 1", entry.deviceName)
        assertEquals("a1b2c3d4", entry.serverId)
        assertEquals("Default", entry.serverName)
        assertEquals("adguard_dns_filter", entry.blocklistId)
        assertEquals("||ads.example.org^", entry.rule)
        assertEquals("A", entry.requestType)
        assertEquals("RcodeSuccess", entry.responseCode)
        assertEquals("DOH", entry.protocol)
        assertEquals(AdGuardLogContent.Trackers, entry.content)
        assertEquals("Google", entry.company)
        assertEquals("US", entry.destinationCountry)
        assertEquals("DE", entry.client.country)
        assertEquals("Example Network", entry.client.network)
        assertEquals(64500L, entry.client.asn)
        assertNull(entry.client.ipAddress)
    }

    @Test
    fun `the client's address and city are read when AdGuard logs them`() = runTest {
        enqueue(
            """{"items":[{"unique_id":"1","time_millis":5,"request":{"domain":"a.com"},
               "response":{"ip_info":{"ip_address":"192.0.2.10","client_city":"Berlin"}}}],"has_older_data":false}""",
        )
        val client = page(AdGuardLogOrigin.Website).value().entries.single().client
        assertEquals("192.0.2.10", client.ipAddress)
        assertEquals("Berlin", client.city)
    }

    @Test
    fun `an official company id that only repeats the domain is left out`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Official))
        val companies = page(AdGuardLogOrigin.Official).value().entries.associate { it.domain to it.company }

        assertEquals("google", companies["ads.example.org"])
        assertNull("www.tiktok.com is of tiktok.com", companies["www.tiktok.com"])
        assertNull(companies["example.com"])
    }

    @Test
    fun `rows without a name or a time, and nulls, are skipped`() = runTest {
        enqueue("""{"items":[null,{"time_millis":5},{"time_millis":5,"request":{"domain":" "}},{"request":{"domain":"a.com"}},
            {"time_millis":7,"request":{"domain":"b.com"}}]}""")
        assertEquals(listOf("b.com"), page(AdGuardLogOrigin.Website).value().entries.map { it.domain })
        enqueue("""{"items":[null,{"time_millis":5},{"domain":"a.com"},{"time_millis":7,"domain":"b.com"}]}""")
        assertEquals(listOf("b.com"), page(AdGuardLogOrigin.Official).value().entries.map { it.domain })
    }

    // --- only blocked ---

    @Test
    fun `Blocked keeps adult sites logged as modified and drops the rest`() = runTest {
        AdGuardLogOrigin.entries.forEach { origin ->
            enqueue(fixture(origin))
            assertEquals(
                origin.name,
                listOf("ads.example.org", "adult.example", "www.tiktok.com", "mine.example.com"),
                page(origin, blocked).value().entries.map { it.domain },
            )
        }
    }

    @Test
    fun `a page with nothing blocked is empty but still has a next page`() = runTest {
        enqueue(
            """{"items":[{"time_millis":5,"request":{"domain":"a.com"},"response":{"action_status":"MODIFIED",
               "action_source":"PARENTAL_YOUTUBE"}}],"older_data_cursor":"c2","has_older_data":true}""",
        )
        val page = page(AdGuardLogOrigin.Website, blocked).value()
        assertEquals(emptyList<AdGuardLogEntry>(), page.entries)
        assertEquals("c2", page.nextCursor)
    }

    // --- next page ---

    @Test
    fun `the website's next page is the older cursor while there is more`() = runTest {
        enqueue(fixture(AdGuardLogOrigin.Website))
        assertEquals("eyJvbGRlciI6MX0", page(AdGuardLogOrigin.Website).value().nextCursor)
        enqueue("""{"items":[],"older_data_cursor":"x","has_older_data":false}""")
        assertNull(page(AdGuardLogOrigin.Website).value().nextCursor)
        enqueue("""{"items":[],"has_older_data":true}""")
        assertNull(page(AdGuardLogOrigin.Website).value().nextCursor)
    }

    @Test
    fun `a cursor that leads to itself ends the list`() = runTest {
        enqueue("""{"items":[],"older_data_cursor":"same","has_older_data":true}""")
        assertNull(page(AdGuardLogOrigin.Website, cursor = "same").value().nextCursor)
    }

    private fun pages(vararg pages: String) = """{"items":[],"pages":[${pages.joinToString(",")}]}"""
    private fun pageEntry(number: Int, current: Boolean) = """{"page_number":$number,"page_cursor":"c$number","current":$current}"""

    @Test
    fun `the official next page is the one after the current, in a sliding window`() = runTest {
        enqueue(pages(pageEntry(2, false), pageEntry(3, true), pageEntry(4, false), pageEntry(5, false)))
        assertEquals("c4", page(AdGuardLogOrigin.Official).value().nextCursor)
        enqueue(pages(pageEntry(16, false), pageEntry(17, true)))
        assertNull("the last page", page(AdGuardLogOrigin.Official).value().nextCursor)
        enqueue(pages(pageEntry(1, false), pageEntry(2, false)))
        assertNull("no current page", page(AdGuardLogOrigin.Official).value().nextCursor)
        enqueue("""{"items":[],"pages":[]}""")
        assertNull("nothing logged", page(AdGuardLogOrigin.Official).value().nextCursor)
    }

    // --- failures ---

    @Test
    fun `every kind of failure is an ApiResult`() = runTest {
        AdGuardLogOrigin.entries.forEach { origin ->
            enqueue("""{"error_code":"BAD_REQUEST","message":"Invalid cursor","fields":[]}""", 400)
            val refused = page(origin, cursor = "bad") as ApiResult.ServerFailure
            assertEquals(400, refused.status)
            assertEquals("BAD_REQUEST", refused.problems.single().code)
            listOf(401, 403, 500).forEach { status ->
                enqueue("", status)
                assertEquals(status, (page(origin) as ApiResult.ServerFailure).status)
            }
            enqueue("{not json")
            assertTrue(page(origin) is ApiResult.SerializationFailure)
            enqueue("")
            assertTrue(page(origin) is ApiResult.SerializationFailure)
            enqueue("{}")
            assertTrue("no list is broken, not empty", page(origin) is ApiResult.SerializationFailure)
        }
    }

    @Test
    fun `no connection is a network failure`() = runTest {
        server.shutdown()
        AdGuardLogOrigin.entries.forEach { assertTrue(page(it) is ApiResult.NetworkFailure) }
    }

    @Test
    fun `the answers never print a site, a device or a network`() = runTest {
        // A data class prints every field; one log line or crash report would then hold someone's browsing (CLAUDE.md §11).
        enqueue(fixture(AdGuardLogOrigin.Official))
        enqueue(fixture(AdGuardLogOrigin.Website))
        val text = "${official.getQueryLog(timespan = "LAST_DAYS_90").body()} ${web.getQueryLog().body()}"

        listOf("example", "tiktok.com", "Android 1", "64500").forEach { assertTrue("prints $it", it !in text) }
    }
}
