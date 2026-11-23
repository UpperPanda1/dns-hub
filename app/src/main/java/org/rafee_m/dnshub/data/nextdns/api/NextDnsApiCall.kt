package org.rafee_m.dnshub.data.nextdns.api

import org.rafee_m.dnshub.domain.nextdns.ApiResult
import java.io.IOException
import kotlinx.coroutines.CancellationException

internal suspend fun <T> nextDnsApiCall(
    block: suspend () -> ApiResult<T>,
): ApiResult<T> = try {
    block()
} catch (error: CancellationException) {
    throw error
} catch (error: IOException) {
    ApiResult.NetworkFailure(error)
} catch (error: Exception) {
    ApiResult.SerializationFailure(error)
}
