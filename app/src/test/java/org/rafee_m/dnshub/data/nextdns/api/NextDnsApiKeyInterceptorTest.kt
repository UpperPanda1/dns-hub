package org.rafee_m.dnshub.data.nextdns.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.rafee_m.dnshub.domain.account.AccountId

class NextDnsApiKeyInterceptorTest {

    private val account = AccountId("a")

    @Test
    fun `returns key only for an allowed host`() {
        val interceptor = NextDnsApiKeyInterceptor(
            apiKeyProvider = { "test-api-key" },
            allowedHosts = setOf("api.nextdns.io", "ipv4.api.nextdns.io"),
        )

        assertEquals("test-api-key", interceptor.apiKeyFor("api.nextdns.io", account))
        assertEquals("test-api-key", interceptor.apiKeyFor("ipv4.api.nextdns.io", account))
        assertNull(interceptor.apiKeyFor("link-ip.nextdns.io", account))
        assertNull(interceptor.apiKeyFor("example.test", account))
    }

    @Test
    fun `returns no key when signed out`() {
        val interceptor = NextDnsApiKeyInterceptor(
            apiKeyProvider = { null },
            allowedHosts = setOf("api.nextdns.io"),
        )

        assertNull(interceptor.apiKeyFor("api.nextdns.io", account))
    }

    @Test
    fun `returns no key for a request that belongs to no account`() {
        val interceptor = NextDnsApiKeyInterceptor(
            apiKeyProvider = { "test-api-key" },
            allowedHosts = setOf("api.nextdns.io"),
        )

        assertNull(interceptor.apiKeyFor("api.nextdns.io", null))
    }

    @Test
    fun `asks for the key of the request's own account`() {
        val interceptor = NextDnsApiKeyInterceptor(
            apiKeyProvider = { id -> "key-${id.value}" },
            allowedHosts = setOf("api.nextdns.io"),
        )

        assertEquals("key-b", interceptor.apiKeyFor("api.nextdns.io", AccountId("b")))
    }
}
