package org.rafee_m.dnshub.data.nextdns.api

import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.network.nextDnsAccountClient
import org.rafee_m.dnshub.domain.account.AccountId

class NextDnsSessionExpiryInterceptorTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /**
     * Through the production wiring ([nextDnsAccountClient]): the key is added by a **network** interceptor, after
     * this one has handed the request on, so the only place this interceptor can see the key that was really sent
     * is the network response's request.
     */
    private fun client(onUnauthorized: (AccountId, String) -> Unit): OkHttpClient = nextDnsAccountClient(
        base = OkHttpClient(),
        account = { AccountId("a") },
        apiKey = { "key-a" },
        onUnauthorized = onUnauthorized,
        allowedHosts = setOf(server.hostName),
    )

    @Test
    fun `every unauthorized response reports the account and the key it was sent with`() {
        val reports = mutableListOf<Pair<AccountId, String>>()
        val client = client { account, key -> reports += account to key }
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))

        repeat(2) {
            client.newCall(
                Request.Builder().url(server.url("/profiles")).build()
            ).execute().close()
        }

        assertEquals(List(2) { AccountId("a") to "key-a" }, reports)
    }

    @Test
    fun `authRequired forbidden response invalidates session without consuming body`() {
        val invalidations = AtomicInteger(0)
        val client = client { _, _ -> invalidations.incrementAndGet() }
        val body = """{"errors":[{"code":"authRequired"}]}"""
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        )

        val response = client.newCall(
            Request.Builder().url(server.url("/profiles")).build()
        ).execute()

        assertEquals(1, invalidations.get())
        assertEquals(body, response.body.string())
        response.close()
    }

    @Test
    fun `role-related forbidden response does not invalidate session`() {
        val invalidations = AtomicInteger(0)
        val client = client { _, _ -> invalidations.incrementAndGet() }
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setBody("""{"errors":[{"code":"insufficientRole"}]}""")
        )

        client.newCall(
            Request.Builder().url(server.url("/profiles/profile-id")).build()
        ).execute().use { response ->
            assertTrue(response.code == 403)
        }

        assertEquals(0, invalidations.get())
    }
}
