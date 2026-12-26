package org.rafee_m.dnshub.viewmodel.adguard

/**
 * Files in places the user chose in Android's own file picker (a `content://` address), behind an interface so that tests need no
 * Android. Production: [AndroidAdGuardDocuments].
 */
interface AdGuardDocuments {
    /** The first [max] + 1 bytes of [source], so that a file over [max] is noticed without reading all of it; `null` when it can't be read. */
    suspend fun read(source: String, max: Int): ByteArray?

    /** Writes [content] to [destination]; `false` when it couldn't. */
    suspend fun write(destination: String, content: ByteArray): Boolean

    /** Removes the file again that "Save as" has already created, when nothing could be written into it. */
    suspend fun discard(destination: String)
}
