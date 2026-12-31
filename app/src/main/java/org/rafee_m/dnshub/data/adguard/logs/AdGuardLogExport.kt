package org.rafee_m.dnshub.data.adguard.logs

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

// The account's whole log as a file (plan 2026-12-30-adguard-account-settings, Task 4). Private calls, so only for a sign-in with e-mail and password.

/** What is inside the ZIP file: one table, or one JSON object per line. */
enum class AdGuardLogFormat(internal val apiValue: String) { Csv("CSV"), Json("JSON") }

/** AdGuard's own name for the file. */
const val ADGUARD_LOG_FILE_NAME = "dns_query_logs.zip"

private val DOWNLOAD_LINK = Regex("/public_api/v1/query_log/download/([A-Za-z0-9-]+)\\?format=([A-Z]+)")

/** Every ZIP file begins with it. */
private val ZIP_MARK = "PK".encodeUtf8()

/**
 * Hands the log to [write] while it arrives. AdGuard first says where the file is; that link is opened at once and forgotten, and only when it is
 * exactly the address expected.
 *
 * [write] is called **only when the file has begun to arrive**. Opening a file for writing empties it, and the user may have chosen to replace an older
 * log: that one must not be lost because AdGuard said "too many requests" or the connection was gone.
 *
 * @param write reads the stream to its end; `false` when it couldn't store it. It is called on [ioDispatcher], for reading from the network blocks.
 * @return what [write] said. A connection that broke meanwhile is a [ApiResult.NetworkFailure], whatever [write] made of it.
 */
suspend fun AdGuardWebApi.exportLog(
    format: AdGuardLogFormat,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    write: suspend (InputStream) -> Boolean,
): ApiResult<Boolean> =
    when (val prepared = adGuardApiCall { getLogExportLink(format.apiValue).toAdGuardResult() }) {
        is ApiResult.Success -> {
            val link = prepared.value.link?.let(DOWNLOAD_LINK::matchEntire)
            val token = link?.groupValues?.get(1)?.takeIf { link.groupValues[2] == format.apiValue }
            if (token == null) {
                ApiResult.SerializationFailure(IllegalStateException("query_log/download_link without a link the app knows"))
            } else {
                adGuardApiCall {
                    // Around the request too: changing threads after it could be cancelled, and nobody would close the answer.
                    withContext(ioDispatcher) {
                        when (val file = getLogExport(token, format.apiValue).toAdGuardResult()) {
                            is ApiResult.Success -> file.value.use { it.handTo(write, file.status) }
                            is ApiResult.ServerFailure -> file
                            is ApiResult.NetworkFailure -> file
                            is ApiResult.SerializationFailure -> file
                        }
                    }
                }
            }
        }
        is ApiResult.ServerFailure -> prepared
        is ApiResult.NetworkFailure -> prepared
        is ApiResult.SerializationFailure -> prepared
    }

private suspend fun ResponseBody.handTo(write: suspend (InputStream) -> Boolean, status: Int): ApiResult<Boolean> {
    val source = source()
    // `request` waits until that much is there, without taking it away.
    if (!source.request(ZIP_MARK.size.toLong()) || !source.rangeEquals(0, ZIP_MARK)) {
        return ApiResult.SerializationFailure(IllegalStateException("query_log/download without a ZIP file"))
    }
    val content = WatchedStream(source.inputStream())
    val written = write(content)
    return content.broken?.let { ApiResult.NetworkFailure(it) } ?: ApiResult.Success(written, status)
}

/** Remembers that **reading** failed. Whoever copies a stream into a file can't tell the caller which of the two sides it was. */
private class WatchedStream(source: InputStream) : FilterInputStream(source) {
    var broken: IOException? = null
        private set

    override fun read(): Int = watch { super.read() }

    override fun read(b: ByteArray, off: Int, len: Int): Int = watch { super.read(b, off, len) }

    private inline fun watch(read: () -> Int): Int = try {
        read()
    } catch (error: IOException) {
        broken = error
        throw error
    }
}
