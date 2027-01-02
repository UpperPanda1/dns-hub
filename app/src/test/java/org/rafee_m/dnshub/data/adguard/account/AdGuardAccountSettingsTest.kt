package org.rafee_m.dnshub.data.adguard.account

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The account's settings (plan 2026-12-30-adguard-account-settings, Tasks 1 and 2). Answers are AdGuard's of 2026-12-30. */
class AdGuardAccountSettingsTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        web = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun request() = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success).value

    @Test
    fun `the settings as AdGuard sends them`() = runTest {
        answer(
            """{"protection_enabled":true,"statistics_notifications_enabled":false,
               "query_log_settings":{"query_log_enabled":true,"retention":"DAYS_30"},"statistics_settings":{"retention":"NONE"},
               "timezone":{"label":"(UTC+06:00) Asia/Dhaka","offset":"+06:00","id":"Asia/Dhaka"},"theme":"AUTOMATIC","rate_limit_settings":null}""",
        )
        assertEquals(
            AdGuardAccountSettings(
                protected = true,
                keeping = AdGuardKeeping(logging = true, log = AdGuardRetention.Days30, statistics = AdGuardRetention.None),
                timezone = AdGuardTimezone("Asia/Dhaka", "(UTC+06:00) Asia/Dhaka"),
                reports = false,
            ),
            web.accountSettings().value(),
        )
        assertEquals("GET /api/v1/account/settings", request().let { "${it.method} ${it.path}" })
    }

    @Test
    fun `a raised rate limit`() = runTest {
        answer("""{"rate_limit_settings":{"requests_per_second":200,"prefixes":["192.0.2.0/24"]}}""")
        assertEquals(200L, web.accountSettings().value().requestsPerSecond)
    }

    @Test
    fun `the average requests per day, when AdGuard knows one`() = runTest {
        answer("""{"profile":{"email":"me@example.com"},"license":{"request_limits":{"used_requests_count":4884,"daily_average_requests_count":1537}}}""")
        assertEquals(1_537L, web.averageRequests().value())
        assertEquals("GET /api/v1/account", request().let { "${it.method} ${it.path}" })

        listOf("""{"license":{}}""", "{}", """{"license":{"request_limits":{"daily_average_requests_count":0}}}""").forEach {
            answer(it)
            assertEquals(it, null, web.averageRequests().value())
        }
        answer("", code = 401)
        assertTrue(web.averageRequests() is ApiResult.ServerFailure)
        answer("no json")
        assertTrue(web.averageRequests() is ApiResult.SerializationFailure)
    }

    @Test
    fun `what AdGuard leaves out, or what this version doesn't know, is unknown and never off`() = runTest {
        val unknown = AdGuardAccountSettings(null, AdGuardKeeping(null, null, null), null, null)
        listOf(
            "{}",
            """{"query_log_settings":null,"statistics_settings":{},"timezone":{"label":"(UTC) x"}}""",
            """{"query_log_settings":{"retention":"DAYS_365"},"statistics_settings":{"retention":null},"timezone":{"id":" "}}""",
        ).forEach {
            answer(it)
            assertEquals(it, unknown, web.accountSettings().value())
        }
    }

    @Test
    fun `a time zone without a label shows its id`() = runTest {
        answer("""{"timezone":{"id":"UTC"}}""")
        assertEquals(AdGuardTimezone("UTC", "UTC"), web.accountSettings().value().timezone)
    }

    @Test
    fun `refused, broken and offline are failures`() = runTest {
        answer("", 401)
        assertEquals(401, (web.accountSettings() as ApiResult.ServerFailure).status)
        listOf("", "<html>", "[]").forEach {
            answer(it)
            assertTrue(it, web.accountSettings() is ApiResult.SerializationFailure)
        }
        server.shutdown()
        assertTrue(web.accountSettings() is ApiResult.NetworkFailure)
    }

    // --- changing them ---

    /** Every change AdGuard's settings know here, and exactly what is sent for it: nothing else, or another setting would go along. */
    private val bodies = mapOf(
        AdGuardAccountChange.Protection(false) to """{"protection_enabled":false}""",
        AdGuardAccountChange.Logging(false) to """{"query_log_settings":{"query_log_enabled":false}}""",
        AdGuardAccountChange.LogRetention(AdGuardRetention.Hours24) to """{"query_log_settings":{"retention":"HOURS_24"}}""",
        AdGuardAccountChange.StatisticsRetention(AdGuardRetention.None) to """{"statistics_settings":{"retention":"NONE"}}""",
        // Not {"timezone":{"id":…}}, the form it is read in: AdGuard answers 200 to that and changes nothing.
        AdGuardAccountChange.Timezone(AdGuardTimezone("Europe/Berlin", "(UTC+01:00) Europe/Berlin")) to """{"timezone_id":"Europe/Berlin"}""",
        AdGuardAccountChange.Reports(true) to """{"statistics_notifications_enabled":true}""",
    )

    @Test
    fun `a change sends its own field and nothing else`() = runTest {
        for ((change, body) in bodies) {
            answer("")
            assertEquals(Unit, web.changeAccount(change).value())
            val sent = request()
            assertEquals("PUT /api/v1/account/settings", "${sent.method} ${sent.path}")
            assertEquals(body, sent.body.readUtf8())
        }
    }

    @Test
    fun `a refused change says why, where AdGuard does`() = runTest {
        val change = bodies.keys.last()
        answer("""{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"timezone_id","error_code":"FIELD_WRONG_VALUE","message":"Timezone is invalid"}]}""", 400)
        assertEquals(listOf(null, "timezone_id"), (web.changeAccount(change) as ApiResult.ServerFailure).problems.map { it.field })
        for (code in listOf(400, 401, 500)) {
            answer("", code)
            assertEquals(code, (web.changeAccount(change) as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(web.changeAccount(change) is ApiResult.NetworkFailure)
    }

    @Test
    fun `whether a change took is read from the settings, never from the answer to it`() {
        val before = AdGuardAccountSettings(
            protected = true,
            keeping = AdGuardKeeping(logging = true, log = AdGuardRetention.Days90, statistics = AdGuardRetention.Days90),
            timezone = AdGuardTimezone("Asia/Dhaka", "(UTC+06:00) Asia/Dhaka"),
            reports = false,
        )
        val after = AdGuardAccountSettings(
            protected = false,
            keeping = AdGuardKeeping(logging = false, log = AdGuardRetention.Hours24, statistics = AdGuardRetention.None),
            // The offset can have changed since the list was read, with daylight saving time.
            timezone = AdGuardTimezone("Europe/Berlin", "(UTC+02:00) Europe/Berlin"),
            reports = true,
        )
        val unknown = AdGuardAccountSettings(null, AdGuardKeeping(null, null, null), null, null)
        for (change in bodies.keys) {
            assertEquals("$change", listOf(false, true, false), listOf(before, after, unknown).map(change::isIn))
        }
    }

    // --- time zones ---

    @Test
    fun `the time zones in AdGuard's order, without what has no id`() = runTest {
        answer("""[{"label":"(UTC-11:00) Pacific/Midway","offset":"-11:00","id":"Pacific/Midway"},null,{"label":"x"},{"id":"UTC"}]""")
        assertEquals(listOf(AdGuardTimezone("Pacific/Midway", "(UTC-11:00) Pacific/Midway"), AdGuardTimezone("UTC", "UTC")), web.timezones().value())
        assertEquals("GET /api/v1/account/timezones", request().let { "${it.method} ${it.path}" })
        answer("{}")
        assertTrue(web.timezones() is ApiResult.SerializationFailure)
        answer("", 401)
        assertEquals(401, (web.timezones() as ApiResult.ServerFailure).status)
    }

    @Test
    fun `a time zone is found by any part of its name, or its offset`() {
        val zones = listOf("(UTC-05:00) America/New_York", "(UTC+01:00) Europe/Berlin", "(UTC+06:00) Asia/Dhaka").map { AdGuardTimezone(it.substringAfter(' '), it) }
        fun found(query: String) = zones.matching(query).map { it.id }
        assertEquals("typed as people write it", listOf("America/New_York"), found("new york"))
        assertEquals(listOf("America/New_York"), found(" New_York "))
        assertEquals(listOf("Asia/Dhaka"), found("+06"))
        assertEquals(listOf("Europe/Berlin"), found("berlin europe"))
        assertEquals(3, found("  ").size)
        assertEquals(emptyList<String>(), found("atlantis"))
    }
}
