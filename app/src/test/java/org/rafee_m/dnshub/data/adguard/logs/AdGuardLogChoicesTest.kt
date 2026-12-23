package org.rafee_m.dnshub.data.adguard.logs

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** What the log's filters offer (plan 2026-12-23-adguard-log-filters, Task 2); answers shaped as seen live 2026-12-23. */
class AdGuardLogChoicesTest {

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

    @Test
    fun `countries come with their counts, the unknown one by the name the filter needs`() = runTest {
        enqueue(
            """{"stats":[{"country":"","value":{"queries":5}},null,{"country":"US","value":{"queries":9}},{"value":{"queries":1}},
               {"country":"QN","value":{"queries":7}},{"country":"US","value":{"queries":2}}]}""",
        )
        assertEquals(
            listOf(AdGuardLogChoice("US", requests = 9), AdGuardLogChoice("QN", requests = 7), AdGuardLogChoice("UNKNOWN_COUNTRY", requests = 5)),
            official.logCountries(listOf("s1", "s2")).value(),
        )
        assertEquals("GET /oapi/v1/stats/countries?timespan=LAST_DAYS_90&dns_servers=s1&dns_servers=s2&limit=1000", taken())
    }

    @Test
    fun `types come with their counts, for all servers without a server parameter`() = runTest {
        enqueue("""{"stats":[{"category_type":"TRACKERS","queries":2},{"category_type":"ADS","queries":8},{"queries":1}]}""")
        assertEquals(
            listOf(AdGuardLogChoice("ADS", requests = 8), AdGuardLogChoice("TRACKERS", requests = 2)),
            official.logContents(emptyList()).value(),
        )
        assertEquals("GET /oapi/v1/stats/categories?timespan=LAST_DAYS_90", taken())
    }

    @Test
    fun `companies without a name are not offered`() = runTest {
        // Both logs ignore such an id and answer with every request: a filter that filters nothing [live 2026-12-23].
        enqueue(
            """{"companies_stats":[{"company":{"company_id":"proton.me","company_name":null},"stats":{"queries":311}},
               {"company":{"company_id":"meta","company_name":"Meta Platforms, Inc."},"stats":{"queries":4}},null,
               {"company":{"company_id":"google","company_name":"Google"},"stats":{"queries":9}},{"stats":{"queries":1}}]}""",
        )
        assertEquals(
            listOf(AdGuardLogChoice("google", "Google", 9), AdGuardLogChoice("meta", "Meta Platforms, Inc.", 4)),
            web.logCompanies(listOf("s1")).value(),
        )
        assertEquals("GET /api/v1/stats/companies?timespan=LAST_DAYS_90&dns_servers=s1&sort=QUERIES&limit=1000", taken())
    }

    @Test
    fun `whether logging is on, or nobody said`() = runTest {
        enqueue("""{"protection_enabled":true,"query_log_settings":{"query_log_enabled":false,"retention":"NONE"}}""")
        assertEquals(false, web.isLoggingOn().value())
        assertEquals("GET /api/v1/account/settings", taken())
        enqueue("{}")
        assertEquals(null, web.isLoggingOn().value())
    }

    @Test
    fun `failures and answers without a list are failures`() = runTest {
        val reads: List<suspend () -> ApiResult<*>> = listOf(
            { official.logCountries(emptyList()) }, { official.logContents(emptyList()) }, { web.logCompanies(emptyList()) },
        )
        reads.forEach { read ->
            enqueue("{}")
            assertTrue(read() is ApiResult.SerializationFailure)
            enqueue("{not json")
            assertTrue(read() is ApiResult.SerializationFailure)
            enqueue("", 401)
            assertEquals(401, (read() as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        reads.forEach { read -> assertTrue(read() is ApiResult.NetworkFailure) }
    }

    @Test
    fun `what is ticked stays on the page even without requests`() {
        val us = AdGuardLogChoice("US", requests = 9)
        assertEquals(listOf(us, AdGuardLogChoice("FR")), listOf(us).withChosen(mapOf("US" to null, "FR" to null)))
        assertEquals(listOf(AdGuardLogChoice("d1", "Old phone")), emptyList<AdGuardLogChoice>().withChosen(mapOf("d1" to "Old phone")))
    }
}
