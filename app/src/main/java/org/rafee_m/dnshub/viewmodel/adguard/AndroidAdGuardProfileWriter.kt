package org.rafee_m.dnshub.viewmodel.adguard

import android.content.Context
import android.net.Uri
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
    override suspend fun write(destination: String, profile: ByteArray): Boolean = withContext(ioDispatcher) {
        try {
            val stream = context.contentResolver.openOutputStream(Uri.parse(destination), "wt")
            stream?.use { it.write(profile) }
            stream != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            // The app that keeps the files took the permission back.
            false
        }
    }
}
