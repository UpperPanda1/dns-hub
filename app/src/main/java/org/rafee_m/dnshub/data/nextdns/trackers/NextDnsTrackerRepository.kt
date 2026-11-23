package org.rafee_m.dnshub.data.nextdns.trackers

import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApi
import org.rafee_m.dnshub.data.nextdns.api.TrackerInfo
import org.rafee_m.dnshub.data.nextdns.api.nextDnsApiCall
import org.rafee_m.dnshub.data.nextdns.api.toBodyApiResult
import org.rafee_m.dnshub.domain.nextdns.ApiResult
import java.util.concurrent.ConcurrentHashMap

class NextDnsTrackerRepository(
    private val api: NextDnsApi = ApiClient.nextDnsApi,
) {
    private val cache = ConcurrentHashMap<String, TrackerInfo>()

    suspend fun getTrackerInfo(trackerId: String): ApiResult<TrackerInfo> {
        val trimmed = trackerId.trim().lowercase()
        if (trimmed.isEmpty()) {
            return ApiResult.SerializationFailure(IllegalArgumentException("Empty tracker ID"))
        }
        cache[trimmed]?.let {
            return ApiResult.Success(it, 200)
        }

        return nextDnsApiCall {
            val response = api.getTrackerInfo(trimmed).toBodyApiResult()
            if (response is ApiResult.Success) {
                cache[trimmed] = response.value
            }
            response
        }
    }
}
