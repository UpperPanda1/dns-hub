package org.rafee_m.dnshub.data.adguard.auth

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Sign-in, refresh and sign-out requests exactly as AdGuard expects them (docs/API.md §3.2, [live 2026-11-28]). */
class AdGuardAuthRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: AdGuardAuthRepository

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdGuardAuthApi::class.java)
        repository = AdGuardAuthRepository(api = api, clock = { 5_000L })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    private fun form(request: RecordedRequest): Map<String, String> =
        request.body.readUtf8().split('&').associate { pair ->
            val (name, value) = pair.split('=', limit = 2)
            java.net.URLDecoder.decode(name, "UTF-8") to java.net.URLDecoder.decode(value, "UTF-8")
        }

    private val tokenBody =
        """{"access_token":"acc","refresh_token":"ref","expires_in":604799,"token_type":"bearer"}"""

    @Test
    fun `password grant posts the form without a code, then with mfa_token`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":"unauthorized","error_code":"2fa_required","error_description":"2FA is required"}"""),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(tokenBody))

        val first = repository.signInWithPassword("user@example.com", "p&ss=word", code = null)
        val second = repository.signInWithPassword("user@example.com", "p&ss=word", code = "123456")

        assertEquals(AdGuardSignInOutcome.TwoFactorRequired, first)
        assertEquals(
            AdGuardSignInOutcome.Success(AdGuardCredential.OAuth("acc", "ref", 5_000L + 604_799_000L)),
            second,
        )
        taken().let {
            assertEquals("POST", it.method)
            assertEquals("/oapi/v1/oauth_token", it.requestUrl?.encodedPath)
            assertEquals("application/x-www-form-urlencoded", it.getHeader("Content-Type")?.substringBefore(';'))
            assertEquals(
                mapOf("grant_type" to "password", "username" to "user@example.com", "password" to "p&ss=word"),
                form(it),
            )
        }
        assertEquals("123456", form(taken())["mfa_token"])
    }

    @Test
    fun `wrong password is InvalidCredentials`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":"unauthorized","error_code":"bad_credentials","error_description":"Sorry"}"""),
        )

        assertEquals(
            AdGuardSignInOutcome.InvalidCredentials,
            repository.signInWithPassword("user@example.com", "wrong", code = null),
        )
    }

    @Test
    fun `refresh posts the refresh grant and returns new tokens keeping the refresh token when omitted`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"access_token":"acc2","expires_in":10}"""))

        val result = repository.refreshBlocking("ref")

        assertEquals(AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("acc2", "ref", 5_000L + 10_000L)), result)
        assertEquals(mapOf("grant_type" to "refresh_token", "refresh_token" to "ref"), form(taken()))
    }

    @Test
    fun `a rejected refresh token is Rejected, a network problem is Failed`() {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":"invalid_grant","error_code":null,"error_description":"Invalid refresh token"}"""),
        )
        assertEquals(AdGuardRefreshResult.Rejected, repository.refreshBlocking("bad"))

        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(AdGuardRefreshResult.Failed, repository.refreshBlocking("ref"))

        server.shutdown()
        assertEquals(AdGuardRefreshResult.Failed, repository.refreshBlocking("ref"))
    }

    @Test
    fun `revoke sends the refresh token as a query parameter`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200))

        repository.revoke("ref")

        taken().let {
            assertEquals("POST", it.method)
            assertEquals("/oapi/v1/revoke_token", it.requestUrl?.encodedPath)
            assertEquals("ref", it.requestUrl?.queryParameter("refresh_token"))
            assertNull(it.getHeader("Authorization"))
        }
    }

    @Test
    fun `a 400 refresh answer signs out only for invalid_grant`() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant","error_code":null}"""))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error_code":"BAD_REQUEST","fields":[]}"""))

        assertEquals(AdGuardRefreshResult.Rejected, repository.refreshBlocking("bad"))
        assertEquals(AdGuardRefreshResult.Failed, repository.refreshBlocking("ref"))
    }

    @Test
    fun `a 200 refresh without a usable body is Failed, not a sign-out`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"token_type":"bearer"}"""))

        assertEquals(AdGuardRefreshResult.Failed, repository.refreshBlocking("ref"))
        assertEquals(AdGuardRefreshResult.Failed, repository.refreshBlocking("ref"))
    }

    @Test
    fun `the token response never prints its tokens`() {
        val dto = AdGuardTokenResponseDto(accessToken = "secret-a", refreshToken = "secret-r", expiresIn = 1)

        assertEquals(false, dto.toString().contains("secret"))
    }
}
