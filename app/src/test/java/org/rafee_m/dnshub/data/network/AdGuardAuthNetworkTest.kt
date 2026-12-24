package org.rafee_m.dnshub.data.network

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardRefreshResult
import org.rafee_m.dnshub.domain.account.AccountId
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * AG-3 (credential only to the exact host and path rules) and AG-4 (one refresh for parallel 401s; a 401 for an
 * old token never refreshes again or signs out). Real OkHttp clients against MockWebServer; the host the
 * interceptor trusts is MockWebServer's `localhost`, and `127.0.0.1` plays "another host".
 */
class AdGuardAuthNetworkTest {

    private lateinit var server: MockWebServer
    private val account = AccountId("acc-1")

    /** In-memory credential store standing in for the encrypted one (Slice 3). */
    private class FakeCredentials : AdGuardCredentialSource {
        val credentials = ConcurrentHashMap<AccountId, AdGuardCredential>()
        val expired = mutableListOf<AccountId>()
        var adGuardAccountId: Long? = null

        /** Counts reads made while a refresh is running (only possible if the refresh doesn't hold a lock). */
        @Volatile
        var readsDuringRefresh: CountDownLatch? = null
        override fun credential(accountId: AccountId): AdGuardCredential? {
            readsDuringRefresh?.countDown()
            return credentials[accountId]
        }
        override fun adGuardAccountId(accountId: AccountId): Long? = adGuardAccountId
        override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) {
            credentials[accountId] = new
        }
        override fun expire(accountId: AccountId) {
            synchronized(expired) { expired += accountId }
            credentials.remove(accountId)
        }
    }

    private val store = FakeCredentials()
    private val refreshCount = AtomicInteger()

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(
        refresh: (String) -> AdGuardRefreshResult = { error("no refresh expected") },
        clock: () -> Long = System::currentTimeMillis,
    ): OkHttpClient {
        val locks = AdGuardRefreshLocks()
        return OkHttpClient.Builder()
            .addNetworkInterceptor(
                AdGuardCredentialInterceptor(store, allowedHost = server.hostName, allowedScheme = "http", allowedPort = server.port),
            )
            .authenticator(
                AdGuardTokenAuthenticator(
                    credentials = store,
                    locks = locks,
                    refresh = { token -> refreshCount.incrementAndGet(); refresh(token) },
                    allowedHost = server.hostName,
                    clock = clock,
                ),
            )
            .build()
    }

    private fun taggedClient(refresh: (String) -> AdGuardRefreshResult): OkHttpClient =
        client(refresh).newBuilder().addInterceptor(AdGuardRequestTagInterceptor(account)).build()

    private fun request(path: String, host: String = server.hostName): Request =
        Request.Builder()
            .url(server.url(path).newBuilder().host(host).build())
            .tag(AccountId::class.java, account)
            .tag(CredentialStamp::class.java, CredentialStamp())
            .build()

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    // --- AG-3: where credentials go ---

    @Test
    fun `api key goes to official paths with ApiKey and the account header`() {
        store.credentials[account] = AdGuardCredential.ApiKey("k1")
        store.adGuardAccountId = 1000001L
        server.enqueue(MockResponse())

        client().newCall(request("/oapi/v1/user")).execute().close()

        taken().let {
            assertEquals("ApiKey k1", it.getHeader("Authorization"))
            assertEquals("1000001", it.getHeader("X-Account-Id"))
        }
    }

    @Test
    fun `bearer goes to official and private paths`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        repeat(2) { server.enqueue(MockResponse()) }

        client().newCall(request("/oapi/v1/user")).execute().close()
        client().newCall(request("/api/v1/account")).execute().close()

        assertEquals("Bearer t1", taken().getHeader("Authorization"))
        assertEquals("Bearer t1", taken().getHeader("Authorization"))
    }

    @Test
    fun `an api key is never sent to private paths (R2)`() {
        store.credentials[account] = AdGuardCredential.ApiKey("k1")
        server.enqueue(MockResponse())

        client().newCall(request("/api/v1/account")).execute().close()

        assertNull(taken().getHeader("Authorization"))
    }

    @Test
    fun `other paths, other hosts and untagged requests get nothing, and preset headers are stripped`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        store.adGuardAccountId = 7L
        repeat(3) { server.enqueue(MockResponse()) }
        val forged = { r: Request ->
            r.newBuilder().header("Authorization", "Bearer forged").header("X-Account-Id", "9").build()
        }

        client().newCall(forged(request("/public_api/v1/configure/x"))).execute().close()
        client().newCall(forged(request("/oapi/v1/user", host = "127.0.0.1"))).execute().close()
        client().newCall(
            Request.Builder().url(server.url("/oapi/v1/user")).header("Authorization", "Bearer forged").build(),
        ).execute().close()

        repeat(3) {
            taken().let { recorded ->
                assertNull(recorded.getHeader("Authorization"))
                assertNull(recorded.getHeader("X-Account-Id"))
            }
        }
    }

    @Test
    fun `a redirect to another host loses the credential`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        // Same path shape as a real AdGuard call, so only the host rule can strip the credential.
        val elsewhere = server.url("/oapi/v1/user").newBuilder().host("127.0.0.1").build()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", elsewhere.toString()))
        server.enqueue(MockResponse())

        client().newCall(request("/oapi/v1/user")).execute().close()

        assertEquals("Bearer t1", taken().getHeader("Authorization"))
        assertNull(taken().getHeader("Authorization"))
    }

    @Test
    fun `the stamp records the token that was actually sent`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse())
        val call = request("/oapi/v1/user")

        client().newCall(call).execute().close()

        assertEquals("t1", call.tag(CredentialStamp::class.java)?.sentSecret)
    }

    // --- AG-4: refresh ---

    /** Serves 200 for the current token and 401 for anything else, like AdGuard after a refresh (F4). */
    private fun tokenCheckingDispatcher(beforeAnswer: (RecordedRequest) -> Unit = {}) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            beforeAnswer(request)
            val current = (store.credentials[account] as? AdGuardCredential.OAuth)?.accessToken
            return if (request.getHeader("Authorization") == "Bearer $current") {
                MockResponse()
            } else {
                MockResponse().setResponseCode(401)
            }
        }
    }

    @Test
    fun `parallel 401s refresh exactly once and all succeed`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        val allSent = CountDownLatch(5)
        // Every request is answered only after all five were sent with the old token.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") == "Bearer old") {
                    allSent.countDown()
                    allSent.await(5, TimeUnit.SECONDS)
                    return MockResponse().setResponseCode(401)
                }
                return if (request.getHeader("Authorization") == "Bearer new") MockResponse() else MockResponse().setResponseCode(401)
            }
        }
        val client = client(refresh = {
            // Hold the refresh open until the other four authenticators have read the store, or 1 s passes.
            // With the per-account lock they can't read (they wait for the lock), so the timeout ends the wait and
            // exactly one refresh happens. Without the lock they read "old" meanwhile and each refreshes again.
            val others = CountDownLatch(4).also { store.readsDuringRefresh = it }
            others.await(1, TimeUnit.SECONDS)
            store.readsDuringRefresh = null
            AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE))
        })
        val pool = Executors.newFixedThreadPool(5)

        val codes = (1..5).map { pool.submit<Int> { client.newCall(request("/oapi/v1/user")).execute().use { it.code } } }
            .map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdown()

        assertEquals(List(5) { 200 }, codes)
        assertEquals(1, refreshCount.get())
    }

    @Test
    fun `a 401 for a token already replaced retries with the new one and does not refresh (R1)`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        // While request A is on its way with "old", another request refreshes the token (simulated here).
        server.dispatcher = tokenCheckingDispatcher { recorded ->
            if (recorded.getHeader("Authorization") == "Bearer old") {
                store.credentials[account] = AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE)
            }
        }

        val code = client().newCall(request("/oapi/v1/user")).execute().use { it.code }

        assertEquals(200, code)
        assertEquals(0, refreshCount.get())
        assertEquals("Bearer old", taken().getHeader("Authorization"))
        assertEquals("Bearer new", taken().getHeader("Authorization"))
    }

    @Test
    fun `a rejected refresh expires the account once and gives up`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse().setResponseCode(401)) // AdGuard no longer accepts "old"

        val code = client(refresh = { AdGuardRefreshResult.Rejected }).newCall(request("/oapi/v1/user")).execute()
            .use { it.code }

        assertEquals(401, code)
        assertEquals(listOf(account), store.expired)
    }

    @Test
    fun `a failed refresh (offline) gives up without signing out`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse().setResponseCode(401)) // AdGuard no longer accepts "old"

        val code = client(refresh = { AdGuardRefreshResult.Failed }).newCall(request("/oapi/v1/user")).execute()
            .use { it.code }

        assertEquals(401, code)
        assertTrue(store.expired.isEmpty())
    }

    @Test
    fun `a 401 on a private path never refreshes and never signs out (R2)`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse().setResponseCode(401))

        val code = client().newCall(request("/api/v1/account")).execute().use { it.code }

        assertEquals(401, code)
        assertEquals(0, refreshCount.get())
        assertTrue(store.expired.isEmpty())
    }

    // --- Plan §0.7 C2: tokens last 7 days, and some screens start with a private call ---

    @Test
    fun `a 401 on a private path refreshes once when the token has reached its expiry time`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", expiresAtMillis = 5_000L)
        // AdGuard refuses the expired token and accepts only the refreshed one.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Authorization") == "Bearer new") MockResponse() else MockResponse().setResponseCode(401)
        }

        val code = client(
            refresh = { AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", 900_000L)) },
            clock = { 5_000L },
        ).newCall(request("/api/v1/account")).execute().use { it.code }

        assertEquals(200, code)
        assertEquals(1, refreshCount.get())
        assertEquals("Bearer old", taken().getHeader("Authorization"))
        assertEquals("Bearer new", taken().getHeader("Authorization"))
    }

    @Test
    fun `a private write is sent again unchanged after the refresh, and only once`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", expiresAtMillis = 5_000L)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Authorization") == "Bearer new") MockResponse() else MockResponse().setResponseCode(401)
        }
        val change = """{"protection_enabled":false}"""

        val code = client(
            refresh = { AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", 900_000L)) },
            clock = { 5_000L },
        ).newCall(request("/api/v1/account/settings").newBuilder().put(change.toRequestBody("application/json".toMediaType())).build())
            .execute().use { it.code }

        assertEquals(200, code)
        assertEquals(1, refreshCount.get())
        val sent = List(2) { taken() }
        assertEquals(listOf("Bearer old", "Bearer new"), sent.map { it.getHeader("Authorization") })
        assertEquals(listOf("PUT" to change, "PUT" to change), sent.map { it.method to it.body.readUtf8() })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a 401 on a private path with an unexpired token neither refreshes nor signs out`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", expiresAtMillis = 5_000L)
        server.enqueue(MockResponse().setResponseCode(401))

        val code = client(clock = { 4_999L }).newCall(request("/api/v1/account")).execute().use { it.code }

        assertEquals(401, code)
        assertEquals(0, refreshCount.get())
        assertTrue(store.expired.isEmpty())
    }

    @Test
    fun `a refused refresh after a private 401 with an expired token signs the account out`() {
        // The refusal comes from the official token endpoint, not from the private API, so it is trustworthy.
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", expiresAtMillis = 5_000L)
        server.enqueue(MockResponse().setResponseCode(401))

        val code = client(refresh = { AdGuardRefreshResult.Rejected }, clock = { 6_000L })
            .newCall(request("/api/v1/account")).execute().use { it.code }

        assertEquals(401, code)
        assertEquals(listOf(account), store.expired)
    }

    @Test
    fun `api key 401 expires the account only while that key is still current`() {
        store.credentials[account] = AdGuardCredential.ApiKey("k1")
        server.enqueue(MockResponse().setResponseCode(401))
        client().newCall(request("/oapi/v1/user")).execute().close()
        assertEquals(listOf(account), store.expired)

        // A late 401 for an old key must not delete a newer key (CLAUDE.md §11).
        store.expired.clear()
        store.credentials[account] = AdGuardCredential.ApiKey("k-old")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") != "ApiKey k-old") return MockResponse()
                store.credentials[account] = AdGuardCredential.ApiKey("k-new") // user signed in again meanwhile
                return MockResponse().setResponseCode(401)
            }
        }
        val code = client().newCall(request("/oapi/v1/user")).execute().use { it.code }

        assertEquals(200, code) // retried with the new key
        assertTrue(store.expired.isEmpty())
        assertEquals(AdGuardCredential.ApiKey("k-new"), store.credentials[account])
    }

    // --- review 2026-11-28 ---

    @Test
    fun `a persistent 401 after a refresh refreshes only once and gives up`() {
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(401)
        }

        val code = client(refresh = { AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE)) })
            .newCall(request("/oapi/v1/user")).execute().use { it.code }

        assertEquals(401, code)
        assertEquals(1, refreshCount.get())
    }

    @Test
    fun `a request without a stamp never refreshes or signs out`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse().setResponseCode(401))
        val unstamped = Request.Builder().url(server.url("/oapi/v1/user")).tag(AccountId::class.java, account).build()

        val code = client().newCall(unstamped).execute().use { it.code }

        assertEquals(401, code)
        assertEquals(0, refreshCount.get())
        assertTrue(store.expired.isEmpty())
    }

    @Test
    fun `a stamp from an earlier attempt is cleared when nothing is sent`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        server.enqueue(MockResponse())
        val call = request("/oapi/v1/user", host = "127.0.0.1")
        call.tag(CredentialStamp::class.java)?.sentSecret = "stale"

        client().newCall(call).execute().close()

        assertNull(call.tag(CredentialStamp::class.java)?.sentSecret)
    }

    @Test
    fun `another port or scheme on the right host gets no credential`() {
        store.credentials[account] = AdGuardCredential.OAuth("t1", "r1", Long.MAX_VALUE)
        val other = MockWebServer().also { it.start() }
        other.enqueue(MockResponse())
        try {
            val onOtherPort = Request.Builder().url(other.url("/oapi/v1/user"))
                .tag(AccountId::class.java, account).tag(CredentialStamp::class.java, CredentialStamp()).build()
            client().newCall(onOtherPort).execute().close()
            assertNull(requireNotNull(other.takeRequest(1, TimeUnit.SECONDS)).getHeader("Authorization"))
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `a credential that can't be a header value fails the call with an IOException, not a crash`() {
        store.credentials[account] = AdGuardCredential.ApiKey("key\nwith-newline")

        val failure = runCatching { client().newCall(request("/oapi/v1/user")).execute().close() }.exceptionOrNull()

        assertTrue("was $failure", failure is java.io.IOException)
    }

    @Test
    fun `end to end through Retrofit, the tag interceptor makes a 401 refresh and retry`() = runTest {
        // Pins the wiring contract (review #1): AdGuardApi has no @Tag parameters; the per-account client's
        // AdGuardRequestTagInterceptor adds the AccountId and a fresh CredentialStamp to every call.
        store.credentials[account] = AdGuardCredential.OAuth("old", "r1", Long.MAX_VALUE)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Authorization") == "Bearer new") {
                    MockResponse().setBody("""{"email":"user@example.com"}""")
                } else {
                    MockResponse().setResponseCode(401)
                }
        }
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(taggedClient(refresh = { AdGuardRefreshResult.Refreshed(AdGuardCredential.OAuth("new", "r1", Long.MAX_VALUE)) }))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdGuardApi::class.java)

        val response = api.getUser()

        assertEquals(200, response.code())
        assertEquals("user@example.com", response.body()?.email)
        assertEquals(1, refreshCount.get())
    }
}
