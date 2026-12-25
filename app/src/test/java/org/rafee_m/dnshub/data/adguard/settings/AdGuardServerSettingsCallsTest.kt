package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The server-settings read and write (plan 2026-12-17-adguard-settings-foundation-and-security, Task 1) against
 * MockWebServer. Shapes as docs/API.md §3.5 records them (live 2026-11-28): the read is the whole settings object, the
 * write answers 200 with an empty body, a missing server is a 404.
 */
class AdGuardServerSettingsCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdGuardApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    @Test
    fun `reads the server's settings into the registry's values`() = runTest {
        enqueue(
            """{"protection_enabled":true,"safebrowsing_settings":{"enabled":true,"block_dangerous_domains":false,
               "block_nrd":true,"typosquatting_protection_enabled":false,"homoglyph_protection_enabled":true}}""",
        )

        val values = AdGuardSettingRegistry.read((api.serverSettings("s1") as ApiResult.Success).value)

        val request = taken()
        assertEquals("GET", request.method)
        assertEquals("/oapi/v1/dns_servers/s1/settings", request.requestUrl?.encodedPath)
        assertEquals(true, values[AdGuardSettingRegistry.securityEnabled.id])
        assertEquals(false, values[AdGuardSettingRegistry.blockDangerousDomains.id])
        assertEquals(true, values[AdGuardSettingRegistry.blockNewlyRegisteredDomains.id])
        assertEquals(false, values[AdGuardSettingRegistry.typosquatting.id])
        assertEquals(true, values[AdGuardSettingRegistry.homoglyph.id])
    }

    @Test
    fun `a missing server, a refused key, a server error, a bad body and no connection each have their result`() =
        runTest {
            enqueue("""{"message":"Not found","status":404}""", code = 404)
            assertEquals(404, (api.serverSettings("s1") as ApiResult.ServerFailure).status)

            enqueue("", code = 401)
            assertEquals(401, (api.serverSettings("s1") as ApiResult.ServerFailure).status)

            enqueue("", code = 500)
            assertEquals(500, (api.serverSettings("s1") as ApiResult.ServerFailure).status)

            enqueue("{not json")
            assertTrue(api.serverSettings("s1") is ApiResult.SerializationFailure)

            enqueue("")
            assertTrue(api.serverSettings("s1") is ApiResult.SerializationFailure)

            server.shutdown()
            assertTrue(api.serverSettings("s1") is ApiResult.NetworkFailure)
        }

    @Test
    fun `a write is a PUT carrying only the one changed field`() = runTest {
        enqueue("")

        val result = api.setServerSetting("s1", AdGuardSettingRegistry.blockNewlyRegisteredDomains, value = true)

        val request = taken()
        assertTrue(result is ApiResult.Success)
        assertEquals("PUT", request.method)
        assertEquals("/oapi/v1/dns_servers/s1/settings", request.requestUrl?.encodedPath)
        assertEquals(
            JsonParser.parseString("""{"safebrowsing_settings":{"block_nrd":true}}"""),
            JsonParser.parseString(request.body.readUtf8()),
        )
    }

    @Test
    fun `a refused write keeps AdGuard's codes, a missing server is a 404, no connection a network failure`() =
        runTest {
            enqueue(
                """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"safebrowsing_settings",
                   "error_code":"FIELD_WRONG_VALUE","message":"x"}]}""",
                code = 400,
            )
            enqueue("", code = 404)

            val refused = api.setServerSetting("s1", AdGuardSettingRegistry.homoglyph, value = false)
            val gone = api.setServerSetting("s1", AdGuardSettingRegistry.homoglyph, value = false)

            assertEquals(
                listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_VALUE", "safebrowsing_settings")),
                (refused as ApiResult.ServerFailure).problems,
            )
            assertEquals(404, (gone as ApiResult.ServerFailure).status)

            server.shutdown()
            assertTrue(
                api.setServerSetting("s1", AdGuardSettingRegistry.homoglyph, value = true) is ApiResult.NetworkFailure,
            )
        }

    @Test
    fun `a number or an answer is a PUT with only that field, and AdGuard's refusals keep their codes`() = runTest {
        enqueue("")
        assertTrue(api.setServerValue("s1", AdGuardSettingRegistry.blockTtl, 60) is ApiResult.Success)
        val request = taken()
        assertEquals("PUT", request.method)
        assertEquals("/oapi/v1/dns_servers/s1/settings", request.requestUrl?.encodedPath)
        assertEquals("""{"block_ttl_seconds":60}""", request.body.readUtf8())

        enqueue("")
        api.setServerValue("s1", AdGuardSettingRegistry.blockingAnswer, AdGuardBlockingMode("CUSTOM_IP", ipv4 = "203.0.113.9"))
        assertEquals(
            """{"blocking_mode_settings":{"blocking_mode":"CUSTOM_IP","ipv4_blocking_address":"203.0.113.9"}}""",
            taken().body.readUtf8(),
        )

        enqueue(
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"block_ttl_seconds","error_code":"FIELD_WRONG_VALUE",
               "message":"must be less than or equal to 3600"}]}""",
            code = 400,
        )
        val refused = api.setServerValue("s1", AdGuardSettingRegistry.blockTtl, 3601) as ApiResult.ServerFailure
        assertEquals(400, refused.status)
        assertTrue(refused.problems.any { it.code == "FIELD_WRONG_VALUE" })
        listOf(401, 403, 404).forEach { code ->
            enqueue("", code = code)
            assertEquals(code, (api.setServerValue("s1", AdGuardSettingRegistry.blockTtl, 1) as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(api.setServerValue("s1", AdGuardSettingRegistry.blockTtl, 1) is ApiResult.NetworkFailure)
    }
}
