package org.rafee_m.dnshub.data.network

import okhttp3.OkHttpClient
import okhttp3.Request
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
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardRefreshResult
import org.rafee_m.dnshub.domain.account.AccountId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Plan §0.7 Slice 3e: the clients `ApiClient` builds for AdGuard, made with the same factory functions, against
 * MockWebServer (`localhost` plays `api.adguard-dns.io`). The interceptors themselves are tested in
 * `AdGuardAuthNetworkTest`; this pins how they are put together.
 */
class AdGuardClientsTest {

    private lateinit var server: MockWebServer
    private val first = AccountId("acc-1")
    private val second = AccountId("acc-2")
    private val credentials = FakeCredentials()
    private val refreshes = AtomicInteger()

    private class FakeCredentials : AdGuardCredentialSource {
        val stored = ConcurrentHashMap<AccountId, AdGuardCredential>()
        val expired = mutableListOf<AccountId>()
        override fun credential(accountId: AccountId): AdGuardCredential? = stored[accountId]
        override fun adGuardAccountId(accountId: AccountId): Long? = null
        override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) {
            stored[accountId] = new
        }
        override fun expire(accountId: AccountId) {
            synchronized(expired) { expired += accountId }
            stored.remove(accountId)
        }
    }

    /** Stands in for `ApiClient`'s shared base client, which sets the desktop-Chrome User-Agent for NextDNS. */
    private val base = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", CHROME_UA).build())
        }
        .build()

    private val headers = AdGuardHeadersInterceptor(userAgent = adGuardUserAgent("9.8.7"), language = { "de-DE" })

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun accountClient(
        account: AccountId,
        headers: AdGuardHeadersInterceptor = this.headers,
        refresh: (String) -> AdGuardRefreshResult = { error("no refresh expected") },
    ): OkHttpClient = adGuardAccountClient(
        base = base,
        account = account,
        credentials = credentials,
        locks = AdGuardRefreshLocks(),
        refresh = { token -> refreshes.incrementAndGet(); refresh(token) },
        headers = headers,
        allowedHost = server.hostName,
        allowedScheme = "http",
        allowedPort = server.port,
    )

    private fun call(client: OkHttpClient, path: String = "/oapi/v1/user"): Int =
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code }

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    @Test
    fun `adguard requests carry the DNS Hub user agent instead of the base client's`() {
        credentials.stored[first] = AdGuardCredential.ApiKey("k1")
        server.enqueue(MockResponse())

        call(accountClient(first))

        assertEquals("DNSHub/9.8.7 (Android)", taken().getHeader("User-Agent"))
    }

    @Test
    fun `adguard requests carry the app language, and none when there is no language`() {
        credentials.stored[first] = AdGuardCredential.ApiKey("k1")
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())

        call(accountClient(first))
        call(accountClient(first, headers = AdGuardHeadersInterceptor(adGuardUserAgent("1"), language = { " " })))

        assertEquals("de-DE", taken().getHeader("Accept-Language"))
        assertNull(taken().getHeader("Accept-Language"))
    }

    @Test
    fun `each account's client sends only that account's credential`() {
        credentials.stored[first] = AdGuardCredential.ApiKey("key-one")
        credentials.stored[second] = AdGuardCredential.OAuth("token-two", "r2", Long.MAX_VALUE)
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())

        call(accountClient(first))
        call(accountClient(second))

        assertEquals("ApiKey key-one", taken().getHeader("Authorization"))
        assertEquals("Bearer token-two", taken().getHeader("Authorization"))
    }

    @Test
    fun `a 401 through an account client refreshes once, stores the new token and retries`() {
        credentials.stored[first] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Authorization") == "Bearer new") MockResponse() else MockResponse().setResponseCode(401)
        }
        val client = accountClient(first, refresh = { token ->
            assertEquals("r1", token)
            AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE))
        })

        assertEquals(200, call(client))
        assertEquals(1, refreshes.get())
        assertEquals(AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE), credentials.stored[first])
    }

    @Test
    fun `a redirect to another host loses the credential`() {
        // MockWebServer listens on "localhost"; "127.0.0.1" reaches the same server under another host name.
        // Pins the outcome, not the layer: OkHttp's redirect step also drops `Authorization` across hosts, so this
        // test alone passes even with the credential interceptor added as an application interceptor (mutation
        // checked 2026-12-01); that mistake is caught by the refresh test (the retried request gets no token).
        credentials.stored[first] = AdGuardCredential.ApiKey("k1")
        val elsewhere = server.url("/oapi/v1/elsewhere").newBuilder().host("127.0.0.1").build()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", elsewhere.toString()))
        server.enqueue(MockResponse())

        call(accountClient(first))

        assertEquals("ApiKey k1", taken().getHeader("Authorization"))
        assertNull(taken().getHeader("Authorization"))
    }

    @Test
    fun `the auth client sends no credential and never refreshes`() {
        credentials.stored[first] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse().setResponseCode(401))

        val client = adGuardAuthClient(base, headers)
        val code = client.newCall(
            Request.Builder().url(server.url("/oapi/v1/oauth_token")).tag(AccountId::class.java, first).build(),
        ).execute().use { it.code }

        val recorded = taken()
        assertEquals(401, code)
        assertNull(recorded.getHeader("Authorization"))
        assertEquals("DNSHub/9.8.7 (Android)", recorded.getHeader("User-Agent"))
        assertEquals(0, refreshes.get())
        assertTrue(credentials.expired.isEmpty())
    }

    private companion object {
        const val CHROME_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/148.0.0.0"
    }
}
