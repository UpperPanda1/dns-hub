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
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The website's "Check a domain" call (plan 2026-12-27-adguard-check-domain, Task 2); the answers are AdGuard's of 2026-12-27. */
class AdGuardDomainChecksTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        web = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private suspend fun answer(body: String, status: Int = 200): ApiResult<AdGuardDomainCheck> {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
        return web.checkDomain("d1", "example.net")
    }

    private suspend fun check(body: String) = (answer(body) as ApiResult.Success).value

    @Test
    fun `asks for one device and one name, and sends nothing else`() = runTest {
        server.enqueue(MockResponse().setBody("""{"action_status":"NONE"}"""))
        web.checkDomain("d1", "xn--mnchen-3ya.de")
        val request = server.takeRequest(1, TimeUnit.SECONDS)
        assertEquals("GET /api/v1/devices/d1/filtering_info?domain=xn--mnchen-3ya.de", "${request?.method} ${request?.path}")
    }

    @Test
    fun `each kind of answer names what decided it`() = runTest {
        assertEquals(
            AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.UserRule, rule = "||example.net^"),
            check("""{"action_status":"REQUEST_BLOCKED","action_source":"USER_FILTER","filter_id":null,"rule_text":"||example.net^","blocked_service_id":null,"filtering_category_id":null}"""),
        )
        assertEquals(
            AdGuardDomainCheck(AdGuardLogResult.Unblocked, AdGuardLogSource.UserRule, rule = "@@||doubleclick.net^"),
            check("""{"action_status":"REQUEST_ALLOWED","action_source":"USER_FILTER","rule_text":"@@||doubleclick.net^"}"""),
        )
        assertEquals(
            AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Blocklist, blocklistId = "custom_5113", rule = "||wikipedia.org^\$important"),
            check("""{"action_status":"REQUEST_BLOCKED","action_source":"FILTERS","filter_id":"custom_5113","rule_text":"||wikipedia.org^${'$'}important"}"""),
        )
        assertEquals(
            AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Service, serviceId = "facebook"),
            check("""{"action_status":"REQUEST_BLOCKED","action_source":"PARENTAL_BLOCKED_SERVICE","blocked_service_id":"facebook"}"""),
        )
        assertEquals(
            AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Category, categoryId = "news"),
            check("""{"action_status":"REQUEST_BLOCKED","action_source":"PARENTAL_FILTERING_CATEGORY","filtering_category_id":"news"}"""),
        )
        assertEquals(AdGuardDomainCheck(AdGuardLogResult.Processed), check("""{"action_status":"NONE","action_source":null}"""))
    }

    @Test
    fun `an adult site counts as blocked and safe search as modified, as in the log`() = runTest {
        assertEquals(AdGuardLogResult.Blocked, check("""{"action_status":"MODIFIED","action_source":"PARENTAL_ADULT","rule_text":"a.example"}""").result)
        assertEquals(AdGuardLogResult.Modified, check("""{"action_status":"MODIFIED","action_source":"PARENTAL_SAFE_SEARCH","rule_text":"b.example"}""").result)
    }

    @Test
    fun `a status that is missing or unknown is never taken for not blocked`() = runTest {
        listOf("{}", """{"action_status":null}""", """{"action_status":"UNKNOWN"}""", """{"action_status":"QUARANTINED"}""").forEach {
            assertTrue(it, answer(it) is ApiResult.SerializationFailure)
        }
    }

    @Test
    fun `a reason AdGuard adds later keeps the answer and leaves the reason out`() = runTest {
        assertEquals(AdGuardDomainCheck(AdGuardLogResult.Blocked), check("""{"action_status":"REQUEST_BLOCKED","action_source":"QUANTUM"}"""))
    }

    @Test
    fun `failures stay failures`() = runTest {
        assertEquals(503, (answer("""{"success":false}""", 503) as ApiResult.ServerFailure).status)
        assertEquals(404, (answer("""{"message":"Not Found","status":"404"}""", 404) as ApiResult.ServerFailure).status)
        assertTrue(answer("<html>") is ApiResult.SerializationFailure)
        assertTrue(answer("") is ApiResult.SerializationFailure)
        server.shutdown()
        assertTrue(web.checkDomain("d1", "example.net") is ApiResult.NetworkFailure)
    }
}
