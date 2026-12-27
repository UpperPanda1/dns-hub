package org.rafee_m.dnshub.data.adguard.settings

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The blocked categories of a server (plan 2026-12-27-adguard-parental-categories). Shapes as read live on 2026-12-27: only the
 * website's own call shows them, the official settings never do.
 */
class AdGuardCategoriesTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private lateinit var web: AdGuardWebApi

    private var official = MockResponse().setBody(
        """{"parental_control_settings":{"enabled":true},"user_rules_settings":{"enabled":true,"rules":[]},
           "access_settings":{"enabled":true,"allowed_clients":[],"blocked_clients":[],"blocked_domain_rules":[]}}""",
    )
    private var website = categories("""{"id":"news","enabled":true},{"id":"software","enabled":true}""")

    private fun categories(entries: String) = MockResponse().setBody(
        """{"enabled":true,"blocked_filtering_categories":[$entries],"blocked_groups":[{"group_name":"ai","enabled":false}],"blocked_services":[]}""",
    )

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        // The two reads run at the same time, so the answer goes by the path and not by the order.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().startsWith("/api/")) website else official
        }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        api = retrofit.create(AdGuardApi::class.java)
        web = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun requests() = generateSequence { server.takeRequest(200, TimeUnit.MILLISECONDS) }.map { "${it.method} ${it.path}" }.toSet()

    @Test
    fun `a password sign-in reads the settings and the categories`() = runTest {
        val read = (api.settingsWithCategories("s1", web) as ApiResult.Success).value
        assertEquals(listOf(AdGuardListEntry("news", true), AdGuardListEntry("software", true)), read.parental?.blockedCategories)
        assertEquals("the rest is AdGuard's official answer", true, read.parental?.enabled)
        assertEquals(setOf("GET /oapi/v1/dns_servers/s1/settings", "GET /api/v1/dns_servers/s1/settings/parental"), requests())
    }

    @Test
    fun `an API key asks only the official API`() = runTest {
        assertNull((api.settingsWithCategories("s1", null) as ApiResult.Success).value.parental?.blockedCategories)
        assertEquals("never seen, so never asked about", false, gate(null)?.softwareBlocked)
        assertEquals(setOf("GET /oapi/v1/dns_servers/s1/settings"), requests())
    }

    private suspend fun gate(web: AdGuardWebApi?) = (api.serverGate("s1", web) as ApiResult.Success).value

    @Test
    fun `the gate knows whether Software is blocked`() = runTest {
        assertEquals(true, gate(web)?.softwareBlocked)
        website = categories("""{"id":"software","enabled":false}""")
        assertEquals(false, gate(web)?.softwareBlocked)
        assertEquals(true, gate(web)?.parentalOn)
    }

    @Test
    fun `categories that can't be read are unknown, never off, and spoil nothing else`() = runTest {
        val broken = listOf(404, 401, 500, 429).map { MockResponse().setResponseCode(it) } + listOf(
            MockResponse().setBody("{not json"),
            MockResponse(),
            MockResponse().setBody("""{"enabled":true}"""),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START),
            categories(""),
            categories("""{"id":"news","enabled":true}"""),
            categories("""{"id":"software"}"""),
            categories("null"),
        )
        broken.forEachIndexed { index, answer ->
            website = answer
            val gate = gate(web)
            assertNull("case $index", gate?.softwareBlocked)
            assertEquals(emptyList<String>(), gate?.rules)
        }
    }

    @Test
    fun `without the official settings there is no answer`() = runTest {
        official = MockResponse().setResponseCode(404)
        assertEquals(404, (api.settingsWithCategories("s1", web) as ApiResult.ServerFailure).status)
        assertTrue(api.serverGate("s1", web) is ApiResult.ServerFailure)
    }

    @Test
    fun `an official answer without Parental control keeps the categories`() = runTest {
        official = MockResponse().setBody("{}")
        assertEquals(2, (api.settingsWithCategories("s1", web) as ApiResult.Success).value.parental?.blockedCategories?.size)
    }
}
