package org.rafee_m.dnshub.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The one-slot cache behind `ApiClient.adGuardApiFor` / `nextDnsApiFor`. */
class SingleSlotCacheTest {

    private val created = AtomicInteger()
    private val cache = SingleSlotCache<String, Any> { key -> created.incrementAndGet(); Any() to key }

    @Test
    fun `asking again for the same key returns the same object without building it again`() {
        val first = cache.get("a")

        assertSame(first, cache.get("a"))
        assertEquals(1, created.get())
    }

    @Test
    fun `another key gets its own object and replaces the slot`() {
        val a = cache.get("a")
        val b = cache.get("b")
        val aAgain = cache.get("a")

        assertNotSame(a, b)
        assertNotSame(a, aAgain) // one slot: "b" dropped "a"
        assertEquals(3, created.get())
    }

    @Test
    fun `threads asking for the same key at once get one object`() {
        val others = 7
        val othersAsking = CountDownLatch(others)
        val slowCache = SingleSlotCache<String, Any> { _ ->
            // The first builder waits until every other thread has started asking (or 1 s). With the lock the
            // others wait for it and then find the slot filled; without it they would each build their own.
            if (created.incrementAndGet() == 1) othersAsking.await(1, TimeUnit.SECONDS)
            Any()
        }
        val pool = Executors.newFixedThreadPool(others + 1)

        val first = pool.submit<Any> { slowCache.get("a") }
        val rest = (1..others).map { pool.submit<Any> { othersAsking.countDown(); slowCache.get("a") } }
        val results = (listOf(first) + rest).map { it.get(5, TimeUnit.SECONDS) }
        pool.shutdown()

        assertEquals(1, created.get())
        assertEquals(1, results.distinct().size)
    }
}
