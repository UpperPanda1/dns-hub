package org.rafee_m.dnshub.data.adguard.stats

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsBlocked
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsClient
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The statistics from the website's one call and from seven official ones (plan 2026-12-23-adguard-stats, Task 3). */
class AdGuardStatsReadsTest {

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

    private fun query(span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24, countries: List<String> = emptyList()) =
        AdGuardStatsQuery(span, serverIds = listOf("s1"), deviceIds = emptyList(), countries = countries)

    private val wide = AdGuardStatsQuery(AdGuardStatsSpan.Days90, listOf("s1", "s2"), listOf("d1", "d2"), listOf("US", "QN"))

    /** OkHttp's list of public suffixes can't be read in a JVM test ([org.rafee_m.dnshub.data.network.siteOf]). */
    private fun site(domain: String) = domain.split('.').takeLast(2).joinToString(".")

    /** The seven official answers by path; [changed] replaces some of them. They are asked in parallel, so in any order. */
    private fun officialAnswers(changed: Map<String, MockResponse> = emptyMap()) {
        val bodies = mapOf(
            "time" to adGuardFixture("official/stats_time_24h.json"),
            "categories" to adGuardFixture("official/stats_categories.json"),
            // Not `stats/companies`: it leaves out companies without a name (docs/API.md §3.3).
            "companies/detailed" to """{"stats":[{"company_name":"Google","value":{"queries":190,"blocked":5}},
                {"company_name":null,"top_queries_domain":"grpc.chat.signal.org","value":{"queries":88,"blocked":1}}],"navigation":{}}""",
            "countries" to adGuardFixture("official/stats_countries.json"),
            "domains" to adGuardFixture("official/stats_domains.json"),
            "filter_lists" to adGuardFixture("official/stats_filter_lists.json"),
            "blocked_parental_categories" to """{"stats":[{"category":"dating","blocked":3}]}""",
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.requestUrl?.encodedPath.orEmpty().removePrefix("/oapi/v1/stats/")
                return changed[name] ?: bodies[name]?.let { MockResponse().setBody(it) } ?: MockResponse().setResponseCode(404)
            }
        }
    }

    // --- the website's call ---

    @Test
    fun `the website is asked once, for the server and the period`() = runTest {
        enqueue(adGuardFixture("web/stats_general_24h.json"))
        web.stats(query())
        assertEquals("GET /api/v1/stats/general?timespan=LAST_HOUR_24&dns_servers=s1", taken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `every filter is sent with all its values`() = runTest {
        enqueue(adGuardFixture("web/stats_general_24h.json"))
        web.stats(wide)
        assertEquals(
            "GET /api/v1/stats/general?timespan=LAST_DAYS_90&dns_servers=s1&dns_servers=s2&devices=d1&devices=d2&countries=US&countries=QN",
            taken(),
        )
    }

    @Test
    fun `the unknown destination alone gets a companion, or the website answers with nearly everything`() = runTest {
        repeat(2) { enqueue(adGuardFixture("web/stats_general_24h.json")) }
        web.stats(query(countries = listOf(UNKNOWN_COUNTRY)))
        assertTrue(taken().endsWith("&countries=UNKNOWN_COUNTRY&countries=ZZ"))
        web.stats(query(countries = listOf("US", UNKNOWN_COUNTRY)))
        assertTrue(taken().endsWith("&countries=US&countries=UNKNOWN_COUNTRY"))
    }

    @Test
    fun `the website's answer fills every card`() = runTest {
        enqueue(adGuardFixture("web/stats_general_24h.json"))
        val stats = web.stats(query()).value()

        assertEquals(AdGuardStatsSpan.Hours24, stats.span)
        assertEquals(25, stats.points.size)
        assertEquals(932L to 5L, stats.requests to stats.blocked)
        assertEquals(189L, stats.points.maxOf { it.requests })
        assertEquals(AdGuardStatsContent(AdGuardLogContent.Ads, 219), stats.contents?.first())
        assertEquals(932L, stats.contents?.sumOf { it.requests })
        assertEquals(AdGuardStatsRow("google", "Google", 190, 5), stats.companies?.get(1))
        assertEquals(listOf("US", "IN", UNKNOWN_COUNTRY, "QN", "SG"), stats.countries?.map { it.id })
        assertEquals(AdGuardStatsRow("site1.example.com", "site1.example.com", 174, 0), stats.domains?.first())
        assertEquals(AdGuardStatsClient(64500, "Example Network 1", "DE", 691, 5), stats.clients?.first())
        assertEquals(listOf(AdGuardStatsBlocked("adguard_dns_filter", 5)), stats.blocklists)
        assertEquals(emptyList<AdGuardStatsBlocked>(), stats.categories)
        assertEquals(932L, stats.encrypted)
    }

    @Test
    fun `an answer with holes loses only what is missing`() = runTest {
        enqueue(
            """{"time_stats":{"combined_stats":{"stats":[null,{"time_millis":9,"value":{"queries":2}},{"time_millis":1,"value":null},{"value":{}}]}},
               "companies_stats":{"stats":[null,{"company":null,"value":{"queries":1}},{"company":{"company_id":"proton.me"},"value":{"queries":1}}]},
               "domains_stats":{"stats":[{"domain":" ","value":{"queries":1}},{"domain":"a.example"}]},
               "category_types_stats":{"stats":[{"category_type":"NEW","queries":4}]},
               "clients_stats":{"stats":[{"network":"no number"}]}}""",
        )
        val stats = web.stats(query()).value()
        assertEquals("in order, without the point that has no time", listOf(1L, 9L), stats.points.map { it.startMillis })
        assertEquals(2L to 0L, stats.requests to stats.blocked)
        assertEquals(listOf(AdGuardStatsRow("proton.me", null, 1, 0)), stats.companies)
        assertEquals(listOf(AdGuardStatsRow("a.example", "a.example", 0, 0)), stats.domains)
        assertEquals("a type without a name here", emptyList<AdGuardStatsContent>(), stats.contents)
        assertEquals(emptyList<AdGuardStatsClient>(), stats.clients)
        assertNull("a missing card is not an empty one", stats.countries)
        assertNull(stats.encrypted)
    }

    @Test
    fun `an answer without the requests over time is broken, not zero`() = runTest {
        listOf("{}", """{"time_stats":null}""", """{"time_stats":{"combined_stats":{}}}""", "", "<html>").forEach { body ->
            enqueue(body)
            assertTrue(body, web.stats(query()) is ApiResult.SerializationFailure)
        }
    }

    @Test
    fun `refusals and a lost connection stay what they are`() = runTest {
        listOf(400, 401, 429, 500).forEach { code ->
            enqueue("", code)
            assertEquals(code, (web.stats(query()) as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(web.stats(query()) is ApiResult.NetworkFailure)
    }

    // --- the website's page with its two cards that are wrong there (plan 2026-12-24-adguard-companies-destinations, E4, E5) ---

    private val topCompanies = """{"companies_stats":[
        {"company":{"company_id":"google","company_name":"Google"},"stats":{"queries":353,"blocked":5}},
        {"company":{"company_id":"meta","company_name":"Meta Platforms, Inc."},"stats":{"queries":322,"blocked":1}},
        {"company":{"company_id":"signal.org","company_name":null},"stats":{"queries":88,"blocked":0}}],"pages":[]}"""
    private val topCountries = """{"stats":[{"country":"SG","value":{"queries":3613,"blocked":67}},{"country":"","value":{"queries":1925,"blocked":29}},
        {"country":"IN","value":{"queries":553,"blocked":1}}],"navigation":{}}"""

    private fun pageAnswers(general: MockResponse? = null, companies: MockResponse? = null, countries: MockResponse? = null) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.encodedPath) {
                "/api/v1/stats/general" -> general ?: MockResponse().setBody(adGuardFixture("web/stats_general_24h.json"))
                "/api/v1/stats/companies" -> companies ?: MockResponse().setBody(topCompanies)
                "/oapi/v1/stats/countries" -> countries ?: MockResponse().setBody(topCountries)
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    @Test
    fun `the tab asks for the page and its two lists, with the same question`() = runTest {
        pageAnswers()
        websiteStats(web, official, wide)
        val filters = "timespan=LAST_DAYS_90&dns_servers=s1&dns_servers=s2&devices=d1&devices=d2&countries=US&countries=QN"
        assertEquals(
            setOf("GET /api/v1/stats/general?$filters", "GET /api/v1/stats/companies?$filters&sort=QUERIES&limit=5", "GET /oapi/v1/stats/countries?$filters&limit=5"),
            List(3) { taken() }.toSet(),
        )
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `a company without a name is on the card, with its site as id`() = runTest {
        pageAnswers()
        val companies = websiteStats(web, official, query()).value().companies
        assertEquals(listOf("google", "meta", "signal.org"), companies?.map { it.id })
        assertEquals(AdGuardStatsRow("signal.org", null, 88, 0), companies?.last())
    }

    @Test
    fun `destinations are the official ones`() = runTest {
        pageAnswers()
        val stats = websiteStats(web, official, query()).value()
        assertEquals(listOf("SG" to 3613L, UNKNOWN_COUNTRY to 1925L, "IN" to 553L), stats.countries?.map { it.id to it.requests })
        assertEquals("the rest is the website's", 932L, stats.requests)
    }

    @Test
    fun `in the last hour destinations stay the website's, the official ones count whole clock hours`() = runTest {
        pageAnswers()
        val stats = websiteStats(web, official, query(AdGuardStatsSpan.Hour1)).value()
        assertEquals(listOf("US", "IN", UNKNOWN_COUNTRY, "QN", "SG"), stats.countries?.map { it.id })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a list that fails leaves the website's own card`() = runTest {
        pageAnswers(companies = MockResponse().setResponseCode(500), countries = MockResponse().setBody("oops"))
        val stats = websiteStats(web, official, query()).value()
        assertEquals("meta", stats.companies?.first()?.id)
        assertEquals("US", stats.countries?.first()?.id)
    }

    @Test
    fun `a refused page is the answer, whatever the lists say`() = runTest {
        pageAnswers(general = MockResponse().setResponseCode(401))
        assertEquals(401, (websiteStats(web, official, query()) as ApiResult.ServerFailure).status)
    }

    @Test
    fun `the unknown destination alone gets its companion in the website's list too`() = runTest {
        pageAnswers()
        websiteStats(web, official, query(countries = listOf(UNKNOWN_COUNTRY)))
        val asked = List(3) { taken() }
        assertTrue(asked.single { "/api/v1/stats/companies" in it }.contains("&countries=UNKNOWN_COUNTRY&countries=ZZ"))
        assertTrue(asked.single { "/oapi/" in it }.contains("countries=UNKNOWN_COUNTRY&limit"))
    }

    // --- the official calls ---

    @Test
    fun `seven official calls carry the same question`() = runTest {
        officialAnswers()
        official.stats(siteOf = ::site, query = wide)
        val filters = "timespan=LAST_DAYS_90&dns_servers=s1&dns_servers=s2&devices=d1&devices=d2&countries=US&countries=QN"
        assertEquals(
            setOf(
                "time?$filters", "categories?$filters", "companies/detailed?$filters&limit=5", "countries?$filters&limit=5",
                "domains?$filters&limit=5", "filter_lists?$filters", "blocked_parental_categories?$filters",
            ),
            List(7) { taken().removePrefix("GET /oapi/v1/stats/") }.toSet(),
        )
        assertEquals(7, server.requestCount)
    }

    @Test
    fun `the unknown destination needs no companion here`() = runTest {
        officialAnswers()
        official.stats(siteOf = ::site, query = query(countries = listOf(UNKNOWN_COUNTRY)))
        repeat(7) { assertTrue(taken().contains("&countries=UNKNOWN_COUNTRY")) }
    }

    @Test
    fun `the official answers fill the same cards, without clients and encryption`() = runTest {
        officialAnswers()
        val stats = official.stats(siteOf = ::site, query = query()).value()
        assertEquals(AdGuardStatsSpan.Hours24, stats.span)
        assertEquals(164L, stats.requests)
        assertEquals(AdGuardStatsContent(AdGuardLogContent.Ads, 5), stats.contents?.first())
        assertEquals(
            "a named one has no id, so it can't be asked for; one without a name is known by its site",
            listOf(AdGuardStatsRow(null, "Google", 190, 5), AdGuardStatsRow("signal.org", null, 88, 1)),
            stats.companies,
        )
        assertEquals(listOf(UNKNOWN_COUNTRY, "QN", "ES"), stats.countries?.map { it.id })
        assertEquals("example.com", stats.domains?.first()?.id)
        assertEquals(listOf(AdGuardStatsBlocked("adguard_dns_filter", 37)), stats.blocklists)
        assertEquals(listOf(AdGuardStatsBlocked("dating", 3)), stats.categories)
        assertNull(stats.clients)
        assertNull(stats.encrypted)
    }

    @Test
    fun `one failed official call loses its card only`() = runTest {
        officialAnswers(mapOf("domains" to MockResponse().setResponseCode(500), "countries" to MockResponse().setBody("oops")))
        val stats = official.stats(siteOf = ::site, query = query()).value()
        assertNull(stats.domains)
        assertNull(stats.countries)
        assertEquals(164L, stats.requests)
        assertEquals(2, stats.companies?.size)
    }

    @Test
    fun `without the requests over time there are no official statistics`() = runTest {
        officialAnswers(mapOf("time" to MockResponse().setResponseCode(401)))
        assertEquals(401, (official.stats(siteOf = ::site, query = query()) as ApiResult.ServerFailure).status)
        officialAnswers(mapOf("time" to MockResponse().setBody("{}")))
        assertTrue(official.stats(siteOf = ::site, query = query()) is ApiResult.SerializationFailure)
    }

    // --- are they kept at all ---

    @Test
    fun `retention none means the statistics are switched off`() = runTest {
        suspend fun kept(settings: String): Boolean? {
            enqueue("""{"query_log_settings":{"query_log_enabled":true},"statistics_settings":$settings}""")
            return web.areStatisticsKept().value().also { assertEquals("GET /api/v1/account/settings", taken()) }
        }
        assertEquals(false, kept("""{"retention":"NONE"}"""))
        assertEquals(true, kept("""{"retention":"DAYS_90"}"""))
        assertNull(kept("null"))
        assertNull(kept("{}"))
    }

    private val AdGuardStats.sizes get() = listOf(contents, companies, countries, domains).map { it?.size }

    @Test
    fun `an empty period is empty lists`() = runTest {
        val none = """{"stats":[]}"""
        enqueue(
            """{"time_stats":{"combined_stats":$none},"category_types_stats":$none,"companies_stats":$none,"countries_stats":$none,"domains_stats":$none,
               "queries_encrypted_stats":{"queries":0,"queries_encrypted":0,"queries_encrypted_percent":0}}""",
        )
        val stats = web.stats(query()).value()
        assertEquals(0L, stats.requests)
        assertEquals(listOf(0, 0, 0, 0), stats.sizes)
    }

    @Test
    fun `the official cards show the five biggest too`() = runTest {
        val lists = (1..7).joinToString { """{"filter_id":"f$it","blocked":$it}""" }
        val categories = (1..6).joinToString { """{"category":"c$it","blocked":$it}""" }
        officialAnswers(
            mapOf(
                "filter_lists" to MockResponse().setBody("""{"stats":[$lists]}"""),
                "blocked_parental_categories" to MockResponse().setBody("""{"stats":[$categories]}"""),
            ),
        )
        val stats = official.stats(siteOf = ::site, query = query()).value()
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), stats.blocklists?.map { it.blocked })
        assertEquals(listOf(6L, 5L, 4L, 3L, 2L), stats.categories?.map { it.blocked })
    }

    @Test
    fun `only the official last hour says that it counts whole clock hours`() = runTest {
        repeat(2) { enqueue(adGuardFixture("web/stats_general_24h.json")) }
        assertEquals(false, web.stats(query(AdGuardStatsSpan.Hour1)).value().wholeHours)
        officialAnswers()
        assertEquals(true, official.stats(siteOf = ::site, query = query(AdGuardStatsSpan.Hour1)).value().wholeHours)
        assertEquals(false, official.stats(siteOf = ::site, query = query(AdGuardStatsSpan.Hours24)).value().wholeHours)
    }
}
