package org.rafee_m.dnshub.data.adguard.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

/**
 * AG-5: the app never calls a deprecated AdGuard endpoint. These are removed in January 2027 or deprecated
 * without a date (docs/API.md §3.1); the v2 replacements must be used. The test reads the Retrofit annotations,
 * so adding a deprecated path anywhere in [AdGuardApi] fails the build.
 */
class AdGuardApiDeprecationTest {

    private val deprecated = setOf(
        "GET oapi/v1/devices",
        "GET oapi/v1/dns_servers",
        "GET oapi/v1/filter_lists",
    )

    private val endpoints: List<String> = AdGuardApi::class.java.declaredMethods.mapNotNull { method ->
        method.getAnnotation(GET::class.java)?.let { "GET ${it.value}" }
            ?: method.getAnnotation(POST::class.java)?.let { "POST ${it.value}" }
            ?: method.getAnnotation(PUT::class.java)?.let { "PUT ${it.value}" }
            ?: method.getAnnotation(DELETE::class.java)?.let { "DELETE ${it.value}" }
    }

    @Test
    fun `the interface is read`() {
        // Guards the test itself: if reflection found nothing, the check below would pass vacuously.
        assertTrue("found ${endpoints.size}", endpoints.size >= 30)
    }

    @Test
    fun `no deprecated endpoint is declared`() {
        assertEquals(emptyList<String>(), endpoints.filter { it in deprecated })
    }

    @Test
    fun `every path is under the official oapi prefix`() {
        // Private dashboard calls (/api/v1/) belong in AdGuardWebApi only (plan D16).
        assertEquals(emptyList<String>(), endpoints.filterNot { it.substringAfter(' ').startsWith("oapi/") })
    }
}
