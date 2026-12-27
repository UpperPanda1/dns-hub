package org.rafee_m.dnshub.viewmodel.adguard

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
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.parentalCategorySetting
import org.rafee_m.dnshub.data.adguard.settings.setServiceBlocked
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Which of AdGuard's two APIs each call of the Parental pages goes to (plan 2026-12-27-adguard-parental-categories). */
class AdGuardParentalCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private lateinit var website: AdGuardWebApi
    private val account = AccountId("a")

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "PUT" -> MockResponse()
                request.path.orEmpty().startsWith("/api/") -> MockResponse().setBody("""{"blocked_filtering_categories":[{"id":"news","enabled":true}]}""")
                else -> MockResponse().setBody("""{"parental_control_settings":{"enabled":true,"blocked_services":[{"id":"tiktok","enabled":false}]}}""")
            }
        }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        api = retrofit.create(AdGuardApi::class.java)
        website = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun calls(password: Boolean) = AdGuardParentalCalls({ api }, { if (password) website else null }, AdGuardServerWrites())
    private fun sent() = generateSequence { server.takeRequest(200, TimeUnit.MILLISECONDS) }.map { "${it.method} ${it.path}" }.toList()
    private val news = listOf(AdGuardListEntry("news", true))

    @Test
    fun `the read after a service was changed brings the categories too`() = runTest {
        val done = calls(password = true).editList(account, "s1", AdGuardSettingRegistry.blockedServices, setServiceBlocked("tiktok", true))
        val reread = ((done as AdGuardListEdit.Written).reread as ApiResult.Success).value
        assertEquals(news, reread.parental?.blockedCategories)
        assertEquals(1, sent().count { it == "PUT /oapi/v1/dns_servers/s1/settings" })
    }

    @Test
    fun `a switch goes to the official API, a category to the website's`() = runTest {
        val calls = calls(password = true)
        assertTrue(calls.write(account, "s1", AdGuardSettingRegistry.parentalEnabled, true) is ApiResult.Success)
        assertTrue(calls.writeValue(account, "s1", parentalCategorySetting("news"), true) is ApiResult.Success)
        assertEquals(
            listOf("PUT /oapi/v1/dns_servers/s1/settings", "PUT /api/v1/dns_servers/s1/settings/parental/filtering_categories"), sent(),
        )
        assertEquals(news, (calls.read(account, "s1") as ApiResult.Success).value.parental?.blockedCategories)
    }

    @Test
    fun `an API key never reaches the website's calls`() = runTest {
        val calls = calls(password = false)
        assertNull((calls.read(account, "s1") as ApiResult.Success).value.parental?.blockedCategories)
        calls.catalog(account)
        calls.editList(account, "s1", AdGuardSettingRegistry.blockedServices, setServiceBlocked("tiktok", true))
        assertTrue(sent().let { all -> all.isNotEmpty() && all.none { "/api/" in it } })
    }
}
