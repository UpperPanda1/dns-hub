package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CancellationException
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Response
import java.io.EOFException
import java.io.IOException

/**
 * Runs one AdGuard DNS request and turns every way it can end into an [ApiResult]: the AdGuard twin of
 * `nextDnsApiCall` (CLAUDE.md §8 "Results").
 *
 * - [CancellationException] is rethrown. Coroutines use it to stop work when, for example, the user leaves the
 *   screen (structured concurrency); swallowing it would keep a cancelled request "alive".
 *   https://kotlinlang.org/docs/cancellation-and-timeouts.html
 * - Gson reports a malformed body as [MalformedJsonException] and an empty one as [EOFException]. Both are
 *   `IOException` subclasses, but they mean "the server sent something unreadable", not "offline", so they
 *   become [ApiResult.SerializationFailure] and are caught **before** the general `IOException`.
 * - Any other [IOException] (no connection, timeout, connection reset) becomes [ApiResult.NetworkFailure].
 * - Anything else, typically Gson failing on an unexpected body or a missing required value, becomes
 *   [ApiResult.SerializationFailure]. This is the one place where catching [Exception] is allowed.
 */
internal suspend fun <T> adGuardApiCall(
    block: suspend () -> ApiResult<T>,
): ApiResult<T> = try {
    block()
} catch (error: CancellationException) {
    throw error
} catch (error: MalformedJsonException) {
    ApiResult.SerializationFailure(error)
} catch (error: EOFException) {
    ApiResult.SerializationFailure(error)
} catch (error: IOException) {
    ApiResult.NetworkFailure(error)
} catch (error: Exception) {
    ApiResult.SerializationFailure(error)
}

/** A 2xx answer with a JSON body → [ApiResult.Success]; a 2xx without a body is a broken answer. */
internal fun <T : Any> Response<T>.toAdGuardResult(): ApiResult<T> {
    if (!isSuccessful) return toAdGuardServerFailure()
    val value = body()
        ?: return ApiResult.SerializationFailure(IllegalStateException("Missing response body"))
    return ApiResult.Success(value, code())
}

/** For writes: AdGuard answers 200/202/204 with **no body** (docs/API.md §3.5), so only the status matters. */
internal fun Response<*>.toAdGuardEmptyResult(): ApiResult<Unit> =
    if (isSuccessful) ApiResult.Success(Unit, code()) else toAdGuardServerFailure()

/**
 * A non-2xx answer → [ApiResult.ServerFailure] with the codes [AdGuardErrorParser] could read. The error body can
 * be read only once, so this must be the only reader.
 */
internal fun Response<*>.toAdGuardServerFailure(): ApiResult.ServerFailure =
    ApiResult.ServerFailure(
        status = code(),
        problems = AdGuardErrorParser.parse(errorBody()?.string()),
    )
