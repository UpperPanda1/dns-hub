package org.rafee_m.dnshub.data.adguard.home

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
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** What Home reads (plan 2026-12-24-adguard-home, Task 2). */
class AdGuardHomeReadsTest {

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

    // --- the account's totals ---

    @Test
    fun `the website's totals come with the period before and the companies`() = runTest {
        enqueue(adGuardFixture("web/stats_dashboard_7d.json"))
        val totals = web.homeTotals(AdGuardStatsSpan.Days7).value()

        assertEquals("GET /api/v1/stats/dashboard?timespan=LAST_DAYS_7", taken())
        assertEquals(AdGuardStatsSpan.Days7, totals.stats.span)
        assertEquals(8, totals.stats.points.size)
        assertEquals(6733L to 177L, totals.stats.requests to totals.stats.blocked)
        assertEquals(26L, totals.companies)
        assertEquals(163L to 30L, totals.blockedBefore to totals.companiesBefore)
        assertFalse(totals.stats.wholeHours)
    }

    @Test
    fun `without the period before there is just no comparison`() = runTest {
        val points = """"combined_stats":{"stats":[{"time_millis":1,"value":{"queries":5,"blocked":1}},null]}"""
        listOf("""{"time_stats":{$points}}""", """{"time_stats":{$points,"prev_overall_stats":null}}""").forEach { body ->
            enqueue(body)
            val totals = web.homeTotals(AdGuardStatsSpan.Hours24).value()
            assertEquals(5L to 1L, totals.stats.requests to totals.stats.blocked)
            assertEquals(listOf(null, null, null), listOf(totals.companies, totals.blockedBefore, totals.companiesBefore))
        }
    }

    @Test
    fun `an answer without requests over time is broken, not zero`() = runTest {
        listOf("{}", """{"time_stats":{"prev_overall_stats":{"queries":1}}}""", "", "<html>").forEach { body ->
            enqueue(body)
            assertTrue(body, web.homeTotals(AdGuardStatsSpan.Hours24) is ApiResult.SerializationFailure)
        }
    }

    @Test
    fun `an API key's totals are the official ones, without a comparison`() = runTest {
        enqueue(adGuardFixture("official/stats_time_24h.json"))
        val totals = official.homeTotals(AdGuardStatsSpan.Hours24).value()

        assertEquals("GET /oapi/v1/stats/time?timespan=LAST_HOUR_24", taken())
        assertTrue(totals.stats.requests > 0)
        assertEquals(listOf(null, null, null), listOf(totals.companies, totals.blockedBefore, totals.companiesBefore))

        enqueue(adGuardFixture("official/stats_time_24h.json"))
        assertTrue("the official last hour counts whole hours", official.homeTotals(AdGuardStatsSpan.Hour1).value().stats.wholeHours)
    }

    @Test
    fun `refused and offline are passed on by every read`() = runTest {
        suspend fun reads(): List<ApiResult<*>> = listOf(
            web.homeTotals(AdGuardStatsSpan.Hours24), official.homeTotals(AdGuardStatsSpan.Hours24),
            web.isAccountProtected(), official.deviceCounts(AdGuardStatsSpan.Hours24),
        )
        listOf(400, 401).forEach { code ->
            repeat(4) { enqueue("", code) }
            assertEquals(List(4) { code }, reads().map { (it as ApiResult.ServerFailure).status })
        }
        server.shutdown()
        assertTrue(reads().all { it is ApiResult.NetworkFailure })
    }

    // --- the account's switch ---

    @Test
    fun `the account's switch is on, off, or not known`() = runTest {
        listOf("""{"protection_enabled":true}""" to true, """{"protection_enabled":false}""" to false, "{}" to null).forEach { (body, on) ->
            enqueue(body)
            assertEquals(on, web.isAccountProtected().value())
            assertEquals("GET /api/v1/account/settings", taken())
        }
    }

    @Test
    fun `one server's or device's switch can be read alone`() = runTest {
        listOf("true" to true, "false" to false, "null" to null).forEach { (json, on) ->
            enqueue("""{"protection_enabled":$json}""")
            assertEquals(on, official.isServerProtected("s1").value())
            assertEquals("GET /oapi/v1/dns_servers/s1/settings", taken())
            enqueue("""{"id":"d1","name":"Pixel","settings":{"protection_enabled":$json}}""")
            assertEquals(on, official.isDeviceProtected("d1").value())
            assertEquals("GET /oapi/v1/devices/d1", taken())
        }
        repeat(2) { enqueue("", 404) }
        assertEquals(404, (official.isServerProtected("s1") as ApiResult.ServerFailure).status)
        assertEquals(404, (official.isDeviceProtected("d1") as ApiResult.ServerFailure).status)
    }

    // --- the numbers per device and server ---

    @Test
    fun `every page of the devices' numbers is read`() = runTest {
        enqueue("""{"stats":[{"device_id":"d1","value":{"queries":10,"blocked":2}},null,{"value":{"queries":9}}],"navigation":{"next":{"page_cursor":"C2"}}}""")
        enqueue("""{"stats":[{"device_id":"d2","value":{"queries":5}},{"device_id":"d3"}],"navigation":{"next":null}}""")

        val counts = official.deviceCounts(AdGuardStatsSpan.Days30).value()
        assertEquals(
            mapOf("d1" to AdGuardCounts(10, 2), "d2" to AdGuardCounts(5, 0), "d3" to AdGuardCounts(0, 0)),
            counts,
        )
        assertEquals("GET /oapi/v1/stats/devices?timespan=LAST_DAYS_30&limit=100", taken())
        assertEquals("GET /oapi/v1/stats/devices?timespan=LAST_DAYS_30&limit=100&cursor=C2", taken())
    }

    @Test
    fun `a missing page fails the read, half a sum would look like the whole`() = runTest {
        enqueue("""{"stats":[{"device_id":"d1","value":{"queries":10}}],"navigation":{"next":{"page_cursor":"C2"}}}""")
        enqueue("", 500)
        assertEquals(500, (official.deviceCounts(AdGuardStatsSpan.Days7) as ApiResult.ServerFailure).status)
    }

    @Test
    fun `an answer without the list is broken, not a server without requests`() = runTest {
        enqueue("{}")
        assertTrue(official.deviceCounts(AdGuardStatsSpan.Days7) is ApiResult.SerializationFailure)
    }

    @Test
    fun `a server's numbers are those of its devices`() {
        fun device(id: String, server: String?) = AdGuardDevice(id, id, AdGuardDeviceType.Other, server, true, null)
        val counts = mapOf("a" to AdGuardCounts(10, 1), "b" to AdGuardCounts(5, 2), "c" to AdGuardCounts(7, 0), "gone" to AdGuardCounts(99, 9))
        assertEquals(
            mapOf("s1" to AdGuardCounts(15, 3), "s2" to AdGuardCounts(7, 0)),
            countsByServer(listOf(device("a", "s1"), device("b", "s1"), device("c", "s2"), device("lost", null), device("new", "s2")), counts),
        )
    }
}
