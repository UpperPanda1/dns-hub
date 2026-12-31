package org.rafee_m.dnshub.viewmodel.adguard

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A file is written whole or left empty (plan 2026-12-30-adguard-account-settings, Task 4). */
class CopyWholeOrEmptyTest {

    /** Opening it for writing empties it, as Android's mode "wt" does. */
    private class FakeFile(old: String = "an older log", private val failAfter: Int = Int.MAX_VALUE) {
        var content: ByteArray = old.toByteArray()
        var opened = 0

        fun open(): OutputStream {
            opened++
            content = ByteArray(0)
            return object : ByteArrayOutputStream() {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    super.write(b, off, len)
                    if (count > failAfter) throw IOException("disk full")
                    content = toByteArray()
                }
            }
        }
    }

    private val log = ByteArray(50_000) { it.toByte() }

    @Test
    fun `everything arrives`() = runTest {
        val file = FakeFile()
        assertTrue(copyWholeOrEmpty(ByteArrayInputStream(log), file::open))
        assertArrayEquals(log, file.content)
        assertEquals(1, file.opened)
    }

    @Test
    fun `a place that can't be opened is a no`() = runTest {
        assertFalse(copyWholeOrEmpty(ByteArrayInputStream(log)) { null })
    }

    @Test
    fun `half a file never stays, whichever side fails`() = runTest {
        val full = FakeFile(failAfter = 20_000)
        assertTrue(runCatching { copyWholeOrEmpty(ByteArrayInputStream(log), full::open) }.exceptionOrNull() is IOException)
        assertEquals(0, full.content.size)

        val cut = object : InputStream() {
            private var left = 20_000
            override fun read(): Int = error("parts only")
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (left <= 0) throw IOException("gone") else len.also { left -= it }
        }
        val file = FakeFile()
        assertTrue(runCatching { copyWholeOrEmpty(cut, file::open) }.exceptionOrNull() is IOException)
        assertEquals(0, file.content.size)
    }

    @Test
    fun `cancelling stops it and leaves the file empty`() = runTest {
        val file = FakeFile()
        var parts = 0
        var seen: Throwable? = null
        val copying = launch(Dispatchers.Default) {
            val self = coroutineContext.job
            // It would never end by itself.
            val endless = object : InputStream() {
                override fun read(): Int = error("parts only")
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (++parts == 3) self.cancel()
                    check(parts < 10) { "still reading" }
                    return len
                }
            }
            try {
                copyWholeOrEmpty(endless, file::open)
            } catch (error: Throwable) {
                seen = error
                throw error
            }
        }
        copying.join()
        copying.cancelAndJoin()
        assertTrue("cancelled, not failed: $seen", seen is CancellationException)
        assertEquals("no part after the one under way", 3, parts)
        assertEquals(0, file.content.size)
    }
}
