package org.rafee_m.dnshub.data.adguard.settings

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
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Clearing and removing (plan 2026-12-29-adguard-clear-and-remove, Task 1). Answers are AdGuard's of 2026-12-29. */
class AdGuardClearCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi
    private lateinit var official: AdGuardApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        web = retrofit.create(AdGuardWebApi::class.java)
        official = retrofit.create(AdGuardApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun sent(): String = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }.let { "${it.method} ${it.path}" }

    private val job = """{"operation_id":"973b369f"}"""
    private val done = """{"done":true}"""
    private val one = AdGuardClearScope.Server("s1", "Main")

    @Test
    fun `each scope has its address, and says what is cleared`() = runTest {
        val cases = mapOf(
            (AdGuardClearScope.Device("d1", "TV") to AdGuardClearWhat.Logs) to "DELETE /api/v1/devices/d1/clear_log_stats?mode=QUERY_LOG",
            (one to AdGuardClearWhat.Statistics) to "DELETE /api/v1/dns_servers/s1/clear_log_stats?mode=STATS",
            (AdGuardClearScope.Account to AdGuardClearWhat.Statistics) to "DELETE /api/v1/account/clear_log_stats?mode=STATS",
        )
        for ((case, request) in cases) {
            answer(job)
            answer(done)
            assertEquals(true, (web.clear(case.first, case.second) as ApiResult.Success).value)
            assertEquals(request, sent())
            assertEquals("GET /api/v1/operations/973b369f", sent())
        }
    }

    @Test
    fun `it asks until the job is done, also after a question that failed`() = runTest {
        answer(job)
        answer("""{"done":false}""")
        answer("", 500)
        answer(done)
        assertEquals(true, (web.clear(one, AdGuardClearWhat.Logs) as ApiResult.Success).value)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `a job that never ends is started, not done, and not asked about for ever`() = runTest {
        answer(job)
        repeat(20) { answer("""{"done":false}""") }
        assertEquals(false, (web.clear(one, AdGuardClearWhat.Logs) as ApiResult.Success).value)
        assertEquals(21, server.requestCount)
        answer("{}")
        assertEquals("a job without a name", false, (web.clear(one, AdGuardClearWhat.Logs) as ApiResult.Success).value)
    }

    @Test
    fun `a refusal starts nothing`() = runTest {
        for (code in listOf(400, 401, 404, 500)) {
            answer("", code)
            assertEquals(code, (web.clear(one, AdGuardClearWhat.Logs) as ApiResult.ServerFailure).status)
        }
        assertEquals(4, server.requestCount)
        server.shutdown()
        assertTrue(web.clear(one, AdGuardClearWhat.Logs) is ApiResult.NetworkFailure)
    }

    @Test
    fun `the account's log goes through the official call`() = runTest {
        answer("", 202)
        assertTrue(official.clearAccountLog() is ApiResult.Success)
        assertEquals("DELETE /oapi/v1/query_log", sent())
        answer("", 403)
        assertEquals(403, (official.clearAccountLog() as ApiResult.ServerFailure).status)
    }

    @Test
    fun `all devices of one server`() = runTest {
        answer("")
        assertTrue(web.removeAllDevices("s1") is ApiResult.Success)
        assertEquals("DELETE /api/v1/dns_servers/s1/devices_detailed", sent())
        answer("", 404)
        assertEquals(404, (web.removeAllDevices("s1") as ApiResult.ServerFailure).status)
    }
}
