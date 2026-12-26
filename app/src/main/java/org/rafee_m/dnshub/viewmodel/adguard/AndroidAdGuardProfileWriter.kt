package org.rafee_m.dnshub.viewmodel.adguard

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Writes through Android's **Storage Access Framework**: the user chose the place in the system's "Save as", and the address that came
 * back is writable for this one file. So no storage permission is needed.
 * https://developer.android.com/training/data-storage/shared/documents-files#create-file
 */
internal class AndroidAdGuardProfileWriter(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AdGuardProfileWriter {
    // Drive, Downloads and so on are other apps: what goes wrong there Android throws here again, in several kinds.
    // https://developer.android.com/reference/android/os/Parcel#readException()
    override suspend fun write(destination: String, profile: ByteArray): Boolean = withContext(ioDispatcher) {
        try {
            val stream = context.contentResolver.openOutputStream(destination.toUri(), "wt")
            stream?.use { it.write(profile) }
            stream != null
        } catch (_: IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    override suspend fun discard(destination: String) {
        withContext(ioDispatcher) {
            try {
                DocumentsContract.deleteDocument(context.contentResolver, destination.toUri())
            } catch (_: IOException) {
                // Then an empty file stays: the message says that saving didn't work.
            } catch (_: RuntimeException) {
                // The same.
            }
        }
    }
}
