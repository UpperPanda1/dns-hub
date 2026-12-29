package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebExportLinkDto
import org.rafee_m.dnshub.data.network.AdGuardCredentialSource
import org.rafee_m.dnshub.data.network.AdGuardHeadersInterceptor
import org.rafee_m.dnshub.data.network.AdGuardRefreshLocks
import org.rafee_m.dnshub.data.network.adGuardAccountClient
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Export, import and reset, through the client the app builds for an account. Answers are AdGuard's of 2026-12-29. */
class AdGuardSettingsFileCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    private object Token : AdGuardCredentialSource {
        override fun credential(accountId: AccountId): AdGuardCredential = AdGuardCredential.OAuth("token", "refresh", Long.MAX_VALUE)
        override fun adGuardAccountId(accountId: AccountId): Long? = null
        override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) = error("no refresh expected")
        override fun expire(accountId: AccountId) = error("nobody is signed out here")
    }

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val client = adGuardAccountClient(
            base = OkHttpClient(),
            account = AccountId("a"),
            credentials = Token,
            locks = AdGuardRefreshLocks(),
            refresh = { error("no refresh expected") },
            headers = AdGuardHeadersInterceptor(userAgent = "test", language = { "" }),
            allowedHost = server.hostName,
            allowedScheme = "http",
            allowedPort = server.port,
        )
        web = Retrofit.Builder().baseUrl(server.url("/")).client(client).addConverterFactory(GsonConverterFactory.create()).build()
            .create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun sent(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
    private fun RecordedRequest.line() = "$method $path"

    private val link = "/public_api/v1/settings/export/0f8fad5b-d9cb-469f-a165-70867728950e"

    @Test
    fun `an export asks for the file and fetches it, without the sign-in for the file`() = runTest {
        answer("""{"export_link":"$link"}""")
        answer("""{"version":"v1.1","protection_enabled":true,"ipv4_blocking_address":null,"new_one":[1]}""")
        val file = (web.serverSettingsFile("s1") as ApiResult.Success).value
        assertEquals("with what the app doesn't know, and empty values", """{"version":"v1.1","protection_enabled":true,"ipv4_blocking_address":null,"new_one":[1]}""", file.toString())
        sent().let {
            assertEquals("POST /api/v1/dns_servers/s1/settings/export", it.line())
            assertEquals("Bearer token", it.getHeader("Authorization"))
        }
        sent().let {
            assertEquals("GET $link", it.line())
            assertNull("the link needs no sign-in", it.getHeader("Authorization"))
        }
    }

    @Test
    fun `a link that isn't exactly AdGuard's is never opened`() = runTest {
        val odd = listOf(
            "\"https://evil.example$link\"", "\"//evil.example$link\"", "\"/public_api/v1/settings/export/../../x\"", "\"$link?to=x\"", "\"$link/more\"",
            "\"/public_api/v1/settings/export/\"", "\"/api/v1/account\"", "\"\"", "null",
        )
        for (value in odd) {
            answer("""{"export_link":$value}""")
            assertTrue(value, web.serverSettingsFile("s1") is ApiResult.SerializationFailure)
        }
        answer("{}")
        assertTrue(web.serverSettingsFile("s1") is ApiResult.SerializationFailure)
        assertEquals("only the question, each time", odd.size + 1, server.requestCount)
    }

    @Test
    fun `an export that fails says why, in either step`() = runTest {
        answer("""{"message":"Not Found","status":"404"}""", 404)
        assertEquals(404, (web.serverSettingsFile("s1") as ApiResult.ServerFailure).status)
        answer("""{"export_link":"$link"}""")
        answer("""{"message":"Not Found","status":"404"}""", 404)
        assertEquals(404, (web.serverSettingsFile("s1") as ApiResult.ServerFailure).status)
        answer("""{"export_link":"$link"}""")
        answer("[]")
        assertTrue("no settings in it", web.serverSettingsFile("s1") is ApiResult.SerializationFailure)
        server.shutdown()
        assertTrue(web.serverSettingsFile("s1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `an import sends the whole file, empty values too, as the website's form does`() = runTest {
        answer("""{"protection_enabled":true}""")
        val file = JsonParser.parseString("""{"protection_enabled":true,"ipv6_blocking_address":null,"user_rules":["||a&b^"]}""") as JsonObject
        assertTrue(web.putServerSettingsFile("s1", file) is ApiResult.Success)
        val request = sent()
        assertEquals("POST /api/v1/dns_servers/s1/settings/import", request.line())
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data"))
        val body = request.body.readUtf8()
        assertTrue(body, """form-data; name="settings_file"; filename="settings.json"""" in body)
        assertTrue(body, """{"protection_enabled":true,"ipv6_blocking_address":null,"user_rules":["||a&b^"]}""" in body)
    }

    @Test
    fun `a refused import names the field when AdGuard does`() = runTest {
        answer(
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"user_rules_settings.rules","error_code":"FIELD_REACHED_LIMIT","message":"x"}]}""", 400,
        )
        val refused = web.putServerSettingsFile("s1", JsonObject()) as ApiResult.ServerFailure
        assertEquals(listOf(ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")), refused.problems.filter { it.field != null })
        answer("""{"message":"Bad Request","status":"400"}""", 400)
        assertEquals(400, (web.putServerSettingsFile("s1", JsonObject()) as ApiResult.ServerFailure).status)
        answer("<html>413 Request Entity Too Large</html>", 413)
        assertEquals(413, (web.putServerSettingsFile("s1", JsonObject()) as ApiResult.ServerFailure).status)
    }

    @Test
    fun `a reset is one request without a body`() = runTest {
        answer("")
        assertTrue(web.resetServerSettings("s1") is ApiResult.Success)
        val request = sent()
        assertEquals("PUT /api/v1/dns_servers/s1/settings/reset", request.line())
        assertEquals(0L, request.bodySize)
        answer("", 404)
        assertEquals(404, (web.resetServerSettings("s1") as ApiResult.ServerFailure).status)
        server.shutdown()
        assertTrue(web.resetServerSettings("s1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `the link prints nowhere`() {
        assertFalse(link in AdGuardWebExportLinkDto(link).toString())
    }
}
