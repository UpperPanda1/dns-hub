package org.rafee_m.dnshub.viewmodel.adguard

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads and writes through Android's **Storage Access Framework**: the user chose the file or the place in the system's own picker, and the
 * address that came back is open to the app for this one file. So no storage permission is needed.
 * https://developer.android.com/training/data-storage/shared/documents-files#create-file
 */
internal class AndroidAdGuardDocuments(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AdGuardDocuments {
    // Drive, Downloads and so on are other apps: what goes wrong there Android throws here again, in several kinds.
    // https://developer.android.com/reference/android/os/Parcel#readException()
    override suspend fun read(source: String, max: Int): ByteArray? = withContext(ioDispatcher) {
        try {
            context.contentResolver.openInputStream(source.toUri())?.use { stream ->
                val content = ByteArrayOutputStream()
                val part = ByteArray(PART)
                while (content.size() <= max) {
                    val count = stream.read(part, 0, minOf(PART, max + 1 - content.size()))
                    if (count < 0) break
                    content.write(part, 0, count)
                }
                content.toByteArray()
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    override suspend fun write(destination: String, content: ByteArray): Boolean = withContext(ioDispatcher) {
        try {
            val stream = context.contentResolver.openOutputStream(destination.toUri(), "wt")
            stream?.use { it.write(content) }
            stream != null
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    override suspend fun write(destination: String, content: InputStream): Boolean = withContext(ioDispatcher) {
        try {
            copyWholeOrEmpty(content) { context.contentResolver.openOutputStream(destination.toUri(), "wt") }
        } catch (cancelled: CancellationException) {
            // It is a RuntimeException too, but not a failure.
            throw cancelled
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    override suspend fun discard(destination: String) {
        withContext(ioDispatcher) {
            try {
                val place = destination.toUri()
                // Only an empty one: the user may have chosen a file that was there before.
                val empty = context.contentResolver.openInputStream(place)?.use { it.read() < 0 } ?: false
                if (empty) DocumentsContract.deleteDocument(context.contentResolver, place)
            } catch (_: IOException) {
                // Then an empty file stays: the message says that saving didn't work.
            } catch (_: RuntimeException) {
                // The same.
            }
        }
    }

    private companion object {
        const val PART = 8_192
    }
}
