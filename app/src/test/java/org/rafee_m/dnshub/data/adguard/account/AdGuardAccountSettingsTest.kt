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
}
