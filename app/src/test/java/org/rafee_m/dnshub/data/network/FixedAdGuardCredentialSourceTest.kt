package org.rafee_m.dnshub.data.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * The sign-in's probe client (plan 2026-12-01-adguard-sign-in-and-account, Task 2): a credential that isn't stored
 * yet goes through the same client factory as a stored one, so the same host and header rules apply.
 */
class FixedAdGuardCredentialSourceTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(source: FixedAdGuardCredentialSource): OkHttpClient = adGuardAccountClient(
        base = OkHttpClient(),
        account = AccountId("probe"),
        credentials = source,
        locks = AdGuardRefreshLocks(),
        refresh = { error("no refresh expected") },
        headers = AdGuardHeadersInterceptor(userAgent = adGuardUserAgent("1.0"), language = { "en" }),
        allowedHost = server.hostName,
        allowedScheme = "http",
        allowedPort = server.port,
    )

    private fun authorizationSent(source: FixedAdGuardCredentialSource): String? {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        client(source).newCall(Request.Builder().url(server.url("/oapi/v1/user")).build()).execute().close()
        return requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)).getHeader("Authorization")
    }

    @Test
    fun `sends the API key as ApiKey`() {
        assertEquals("ApiKey key-1", authorizationSent(FixedAdGuardCredentialSource(AdGuardCredential.ApiKey("key-1"))))
    }

    @Test
    fun `sends an OAuth token as Bearer`() {
        val source = FixedAdGuardCredentialSource(AdGuardCredential.OAuth("access-1", "refresh-1", Long.MAX_VALUE))

        assertEquals("Bearer access-1", authorizationSent(source))
    }

    @Test
    fun `a replaced token is kept and expire clears the credential`() {
        val source = FixedAdGuardCredentialSource(AdGuardCredential.OAuth("old", "r", 0))
        val newer = AdGuardCredential.OAuth("new", "r", 1)

        source.replaceToken(AccountId("probe"), newer)
        assertEquals(newer, source.current())
        source.expire(AccountId("probe"))
        assertNull(source.current())
        assertNull(source.credential(AccountId("probe")))
    }
}
