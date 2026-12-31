package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Files in places the user chose in Android's own file picker (a `content://` address), behind an interface so that tests need no
 * Android. Production: [AndroidAdGuardDocuments].
 */
interface AdGuardDocuments {
    /** The first [max] + 1 bytes of [source], so that a file over [max] is noticed without reading all of it; `null` when it can't be read. */
    suspend fun read(source: String, max: Int): ByteArray?

    /** Writes [content] to [destination]; `false` when it couldn't. */
    suspend fun write(destination: String, content: ByteArray): Boolean

    /**
     * Writes [content] to its end, a part at a time, for a file that may be too big for the memory. After a `false`, or when the coroutine was cancelled
     * on the way, the file is empty: never a part of it that looks whole.
     */
    suspend fun write(destination: String, content: InputStream): Boolean

    /** Removes the file again that "Save as" has already created, when nothing could be written into it. */
    suspend fun discard(destination: String)
}

private const val PART = 8_192

/**
 * Copies all of [content] to what [open] gives, or leaves an empty file. It blocks, so call it on a dispatcher for that.
 *
 * `ensureActive` between two parts is what makes a cancelled coroutine stop here: reading a stream is ordinary blocking code and doesn't notice by itself.
 * https://kotlinlang.org/docs/cancellation-and-timeouts.html#cancellation-is-cooperative
 *
 * @param open opens the file **and empties it**; `null` when it can't. Called a second time to empty it after a failure.
 */
internal suspend fun copyWholeOrEmpty(content: InputStream, open: () -> OutputStream?): Boolean {
    val file = open() ?: return false
    var whole = false
    try {
        file.use { out ->
            val part = ByteArray(PART)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = content.read(part)
                if (count < 0) break
                out.write(part, 0, count)
            }
        }
        whole = true
    } finally {
        if (!whole) {
            try {
                open()?.close()
            } catch (_: IOException) {
                // The first failure is the one that counts; the caller says that nothing was saved.
            } catch (_: RuntimeException) {
                // The same: the app behind the file throws several kinds.
            }
        }
    }
    return true
}
