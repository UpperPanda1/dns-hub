package org.rafee_m.dnshub.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

class LazyCatalogTest {
    private val loaded = mutableListOf<String>()
    private val catalog = LazyCatalog { tag -> synchronized(loaded) { loaded += tag }; mapOf("tag" to tag) }

    @Test
    fun `reads nothing until somebody asks, then once`() {
        catalog.use("de")
        assertEquals(emptyList<String>(), loaded)
        repeat(3) { assertEquals("de", catalog.get()["tag"]) }
        assertEquals(listOf("de"), loaded)
    }

    @Test
    fun `another language is read at the next question, the same one isn't`() {
        catalog.use("de")
        catalog.get()
        catalog.use("de")
        catalog.get()
        catalog.use("fr")
        assertEquals("fr", catalog.get()["tag"])
        assertEquals(listOf("de", "fr"), loaded)
    }

    @Test
    fun `without a language there are no texts and nothing is read`() {
        assertEquals(emptyMap<String, Any>(), catalog.get())
        assertEquals(emptyList<String>(), loaded)
    }

    /** The preparation in the background and the first page ask at the same time. */
    @Test
    fun `two threads at once read it once and both get it`() {
        val inside = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        var reads = 0
        val slow = LazyCatalog { reads++; inside.countDown(); goOn.await(5, TimeUnit.SECONDS); mapOf("tag" to it) }
        slow.use("de")
        val answers = java.util.Collections.synchronizedList(mutableListOf<Any?>())
        val first = thread { answers += slow.get()["tag"] }
        inside.await(5, TimeUnit.SECONDS)
        val second = thread { answers += slow.get()["tag"] }
        goOn.countDown()
        first.join(5_000)
        second.join(5_000)
        assertEquals(listOf("de", "de"), answers)
        assertEquals(1, reads)
    }
}
