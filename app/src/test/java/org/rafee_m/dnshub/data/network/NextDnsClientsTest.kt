package org.rafee_m.dnshub.data.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.account.nextDnsKey as apiKey
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The NextDNS client factory end to end against a local server (CLAUDE.md §10: same wiring as `ApiClient`). */
class NextDnsClientsTest {
    private lateinit var server: MockWebServer
    private val a = AccountId("a")
    private val b = AccountId("b")
    private val keys = mutableMapOf(a to "key-a", b to "key-b")

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(
        account: () -> AccountId?,
        allowedHosts: Set<String> = setOf(server.hostName),
        onUnauthorized: (AccountId, String) -> Unit = { _, _ -> },
    ): OkHttpClient = nextDnsAccountClient(
        base = OkHttpClient(),
        account = account,
        apiKey = { id -> keys[id] },
        onUnauthorized = onUnauthorized,
        allowedHosts = allowedHosts,
    )

    private fun OkHttpClient.get(path: String = "/profiles") {
        newCall(Request.Builder().url(server.url(path)).build()).execute().close()
    }

    private fun sentKey(): String? = server.takeRequest(1, TimeUnit.SECONDS)?.getHeader("X-Api-Key")

    @Test
    fun `each request carries the key of the account that was active when it started`() {
        var active: AccountId? = a
        val client = client(account = { active })
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())

        client.get()
        active = b
        client.get()

        assertEquals("key-a", sentKey())
        assertEquals("key-b", sentKey())
    }

    @Test
    fun `a fixed-account client sends that account's key while another account is active`() {
        val fixed = client(account = { b })
        server.enqueue(MockResponse())

        fixed.get()

        assertEquals("key-b", sentKey())
    }

    @Test
    fun `a request that belongs to no account gets no key`() {
        server.enqueue(MockResponse())

        client(account = { null }).get()

        assertNull(sentKey())
    }

    @Test
    fun `no key is sent to a host outside the allowed list`() {
        server.enqueue(MockResponse())

        client(account = { a }, allowedHosts = setOf("api.nextdns.io")).get()

        assertNull(sentKey())
    }

    @Test
    fun `a 401 reports the key that was sent even if the account's key changed meanwhile`() {
        val reports = mutableListOf<Pair<AccountId, String>>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                keys[a] = "key-a2" // the user signed in again while this request was on the way
                return MockResponse().setResponseCode(401)
            }
        }

        client(account = { a }, onUnauthorized = { id, key -> reports += id to key }).get()

        assertEquals(listOf(a to "key-a"), reports)
    }

    @Test
    fun `a 401 for a request without a key reports nothing`() {
        val reports = mutableListOf<Pair<AccountId, String>>()
        server.enqueue(MockResponse().setResponseCode(401))

        client(account = { null }, onUnauthorized = { id, key -> reports += id to key }).get()

        assertEquals(emptyList<Pair<AccountId, String>>(), reports)
    }

    @Test
    fun `a late 401 for the old key keeps the key saved by signing in again`() {
        val accounts = repository()
        runBlocking { accounts.saveSignIn(DnsService.NEXTDNS, "alice@example.com", apiKey("old-key"), true, null) }
        val manager = NextDnsSessionManager(accounts)
        val client = nextDnsAccountClient(
            base = OkHttpClient(),
            account = accounts::activeId,
            apiKey = accounts::nextDnsKey,
            onUnauthorized = manager::unauthorized,
            allowedHosts = setOf(server.hostName),
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // The user signs in again while the request with the old key is still on its way.
                runBlocking {
                    accounts.saveSignIn(DnsService.NEXTDNS, "alice@example.com", apiKey("new-key"), true, null)
                }
                return MockResponse().setResponseCode(401)
            }
        }

        client.get()

        assertEquals("new-key", accounts.activeId()?.let(accounts::nextDnsKey))
    }
}
