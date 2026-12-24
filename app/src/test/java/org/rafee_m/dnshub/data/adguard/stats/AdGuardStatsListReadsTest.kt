package org.rafee_m.dnshub.data.adguard.stats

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
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The complete lists behind two cards of the Stats tab (plan 2026-12-24-adguard-companies-destinations, Task 2). */
class AdGuardStatsListReadsTest {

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
    private fun taken(): String = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }.let { "${it.method} ${it.path}" }
    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value
    private fun site(domain: String) = domain.split('.').takeLast(2).joinToString(".")

    private fun query(span: AdGuardStatsSpan = AdGuardStatsSpan.Days7, countries: List<String> = emptyList()) =
        AdGuardStatsQuery(span, serverIds = listOf("s1"), deviceIds = emptyList(), countries = countries)

    private val wide = AdGuardStatsQuery(AdGuardStatsSpan.Days90, listOf("s1", "s2"), listOf("d1", "d2"), listOf("US", "QN"))
    private val filters = "timespan=LAST_DAYS_90&dns_servers=s1&dns_servers=s2&devices=d1&devices=d2&countries=US&countries=QN"

    /** Shapes as answered on 2026-12-24 (throwaway account), names shortened. */
    private fun webPage(rows: String, pages: String = "[]", top: String = "null") =
        """{"top_queries_stats":$top,"top_blocked_stats":null,"companies_stats":[$rows],"pages":$pages}"""

    private val google = """{"company":{"company_id":"google","company_name":"Google","icon_url":"https://icons.adguard.org/icon?domain=www.google.com"},
        "domains_count":246,"top_queries_domain":"accounts.youtube.com","top_blocked_domain":"ads.example.com","stats":{"queries":5877,"blocked":434,"companies":0}}"""
    private val unnamed = """{"company":{"company_id":"signal.org","company_name":null},"domains_count":2,
        "top_queries_domain":"grpc.chat.signal.org","top_blocked_domain":null,"stats":{"queries":88,"blocked":0}}"""

    private fun officialRow(name: String?, domain: String?, requests: Long) =
        """{"company_name":${name?.let { "\"$it\"" }},"domains_count":2,"top_queries_domain":${domain?.let { "\"$it\"" }},"top_blocked_domain":null,
            "value":{"queries":$requests,"blocked":1}}"""

    // --- companies, website ---

    @Test
    fun `the website's companies are asked once, all of them, with every filter`() = runTest {
        enqueue(webPage(google))
        web.companies(wide)
        assertEquals("GET /api/v1/stats/companies?$filters&sort=QUERIES&limit=1000", taken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `the unknown destination alone gets a companion`() = runTest {
        enqueue(webPage(google))
        web.companies(query(countries = listOf(UNKNOWN_COUNTRY)))
        assertTrue(taken().contains("&countries=UNKNOWN_COUNTRY&countries=ZZ&"))
    }

    @Test
    fun `the website's rows and its top company`() = runTest {
        enqueue(
            webPage(
                "$google,$unnamed",
                top = """{"company":{"company_id":"google","company_name":"Google"},"category_types_stats":{"stats":[
                    {"category_type":"ADS","queries":1869,"queries_percent":31.8},{"category_type":"CDN","queries":1987}]}}""",
            ),
        )
        val companies = web.companies(query()).value()
        assertEquals(
            listOf(
                AdGuardCompany("google", "Google", 5877, 434, 246, "accounts.youtube.com", "ads.example.com"),
                AdGuardCompany("signal.org", null, 88, 0, 2, "grpc.chat.signal.org", null),
            ),
            companies.rows,
        )
        assertEquals("Google", companies.topRequested?.name)
        assertEquals(listOf(AdGuardStatsContent(AdGuardLogContent.Ads, 1869), AdGuardStatsContent(AdGuardLogContent.Cdn, 1987)), companies.topRequested?.contents)
        assertNull("nothing was blocked", companies.topBlocked)
        assertTrue(companies.complete)
        assertNull("sixty minutes even for the last hour", companies.sinceMillis)
    }

    @Test
    fun `the website's top company is left out when it isn't the first of the list`() = runTest {
        // Live 2026-12-24: "Top blocked company" said Google (5 blocked) above a list that begins with tiktok.com (10), which has no name.
        fun row(id: String, name: String?, requests: Long, blocked: Long) =
            """{"company":{"company_id":"$id","company_name":${name?.let { "\"$it\"" }}},"stats":{"queries":$requests,"blocked":$blocked}}"""
        val google = """{"company":{"company_id":"google","company_name":"Google"},"category_types_stats":{"stats":[{"category_type":"ADS","queries":5}]}}"""
        enqueue(
            """{"top_queries_stats":$google,"top_blocked_stats":$google,"pages":[],
                "companies_stats":[${row("google", "Google", 353, 5)},${row("tiktok.com", null, 10, 10)}]}""",
        )
        val companies = web.companies(query()).value()
        assertEquals("the most requested one is right", "google", companies.topRequested?.id)
        assertNull(companies.topBlocked)
    }

    @Test
    fun `more than one page is followed with the same question`() = runTest {
        enqueue(webPage(google, """[{"page_number":1,"page_cursor":"1:2:1","current":true},{"page_number":2,"page_cursor":"1:2:2","current":false}]"""))
        enqueue(webPage(unnamed, """[{"page_number":1,"page_cursor":"1:2:1","current":false},{"page_number":2,"page_cursor":"1:2:2","current":true}]"""))
        val companies = web.companies(wide).value()
        assertEquals(listOf("google", "signal.org"), companies.rows.map { it.id })
        assertTrue(companies.complete)
        taken()
        assertEquals("GET /api/v1/stats/companies?$filters&sort=QUERIES&limit=1000&cursor=1%3A2%3A2", taken().replace("cursor=1:2:2", "cursor=1%3A2%3A2"))
    }

    @Test
    fun `a later page that fails keeps the rows and says that some are missing`() = runTest {
        enqueue(webPage(google, """[{"page_cursor":"a","current":true},{"page_cursor":"b","current":false}]"""))
        enqueue("", 500)
        val companies = web.companies(query()).value()
        assertEquals(listOf("google"), companies.rows.map { it.id })
        assertEquals(false, companies.complete)
    }

    @Test
    fun `a list that never ends stops after five pages`() = runTest {
        repeat(9) { enqueue(webPage(google, """[{"page_cursor":"$it","current":true},{"page_cursor":"${it + 1}","current":false}]""")) }
        val companies = web.companies(query()).value()
        assertEquals(5, server.requestCount)
        assertEquals(5 to false, companies.rows.size to companies.complete)
    }

    @Test
    fun `an answer with holes keeps every request it counts`() = runTest {
        enqueue(webPage("""null,{"company":null,"stats":{"queries":3}},{"company":{"company_id":" "},"top_queries_domain":" ","stats":null}"""))
        assertEquals(
            listOf(AdGuardCompany(null, null, 3, 0, 0, null, null), AdGuardCompany(null, null, 0, 0, 0, null, null)),
            web.companies(query()).value().rows,
        )
        enqueue(webPage(""))
        assertEquals(AdGuardCompanies(emptyList()), web.companies(query()).value())
    }

    @Test
    fun `broken, refused and offline answers stay what they are`() = runTest {
        val reads = listOf<suspend () -> ApiResult<*>>(
            { web.companies(query()) }, { official.companies(query(), ::site) }, { official.destinations(query()) },
        )
        reads.forEach { read ->
            listOf("{}", "", "<html>").forEach { body ->
                enqueue(body)
                assertTrue(body, read() is ApiResult.SerializationFailure)
            }
            listOf(400, 401, 500).forEach { code ->
                enqueue("", code)
                assertEquals(code, (read() as ApiResult.ServerFailure).status)
            }
        }
        server.shutdown()
        reads.forEach { assertTrue(it() is ApiResult.NetworkFailure) }
    }

    // --- companies, official ---

    @Test
    fun `the official companies come from the detailed list, unnamed ones by their site`() = runTest {
        enqueue("""{"stats":[${officialRow("Google", "accounts.youtube.com", 5877)},${officialRow(null, "grpc.chat.signal.org", 88)},${officialRow(null, null, 1)}],"navigation":{"next":null}}""")
        val companies = official.companies(wide, ::site).value()
        assertEquals("GET /oapi/v1/stats/companies/detailed?$filters&limit=1000", taken())
        assertEquals(
            listOf(
                AdGuardCompany(null, "Google", 5877, 1, 2, "accounts.youtube.com", null),
                AdGuardCompany("signal.org", null, 88, 1, 2, "grpc.chat.signal.org", null),
                AdGuardCompany(null, null, 1, 1, 2, null, null),
            ),
            companies.rows,
        )
        assertNull(companies.topRequested)
        assertNull(companies.sinceMillis)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `official pages are followed by their cursor`() = runTest {
        enqueue("""{"stats":[${officialRow("A", "a.example", 2)}],"navigation":{"next":{"page_number":2,"page_cursor":"NEXT"}}}""")
        enqueue("""{"stats":[${officialRow("B", "b.example", 1)}],"navigation":{"next":null}}""")
        val companies = official.companies(query(), ::site).value()
        assertEquals(listOf("A", "B"), companies.rows.map { it.name })
        assertTrue(companies.complete)
        taken()
        assertEquals("GET /oapi/v1/stats/companies/detailed?timespan=LAST_DAYS_7&dns_servers=s1&limit=1000&cursor=NEXT", taken())
    }

    // --- destinations ---

    @Test
    fun `destinations are the official list, the unknown one with its own code`() = runTest {
        enqueue("""{"stats":[{"country":"US","value":{"queries":6540,"blocked":206}},{"country":"","value":{"queries":1925,"blocked":29}},null],"navigation":{"next":null}}""")
        val destinations = official.destinations(wide).value()
        assertEquals("GET /oapi/v1/stats/countries?$filters&limit=1000", taken())
        assertEquals(listOf("US" to 6540L, UNKNOWN_COUNTRY to 1925L), destinations.rows.map { it.id to it.requests })
        assertEquals(29L, destinations.rows.last().blocked)
        assertTrue(destinations.complete)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `the official last hour says since when it counts`() = runTest {
        val answers = mapOf(
            "/oapi/v1/stats/countries" to """{"stats":[],"navigation":{}}""",
            "/oapi/v1/stats/companies/detailed" to """{"stats":[],"navigation":{}}""",
            "/oapi/v1/stats/time" to """{"stats":[{"time_millis":1798124400000,"value":{}},{"time_millis":1798120800000,"value":{}}]}""",
        )
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) =
                MockResponse().setBody(answers.getValue(request.requestUrl?.encodedPath.orEmpty()))
        }
        assertEquals(1_798_120_800_000, official.destinations(query(AdGuardStatsSpan.Hour1)).value().sinceMillis)
        assertEquals(1_798_120_800_000, official.companies(query(AdGuardStatsSpan.Hour1), ::site).value().sinceMillis)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `not knowing since when doesn't cost the list`() = runTest {
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) =
                if ("time" in request.requestUrl?.encodedPath.orEmpty()) MockResponse().setResponseCode(500) else MockResponse().setBody("""{"stats":[]}""")
        }
        assertNull(official.destinations(query(AdGuardStatsSpan.Hour1)).value().sinceMillis)
    }
}
