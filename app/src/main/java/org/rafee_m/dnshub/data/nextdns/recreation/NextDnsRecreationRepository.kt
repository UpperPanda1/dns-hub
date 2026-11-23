package org.rafee_m.dnshub.data.nextdns.recreation

import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApi
import org.rafee_m.dnshub.data.nextdns.api.nextDnsApiCall
import org.rafee_m.dnshub.data.nextdns.api.toEmptyApiResult
import org.rafee_m.dnshub.data.nextdns.api.toJsonApiResult
import org.rafee_m.dnshub.data.nextdns.api.toHexId
import org.rafee_m.dnshub.data.nextdns.resources.UpdateParentalResourceRequest
import org.rafee_m.dnshub.domain.nextdns.ApiResult
import com.google.gson.Gson

class NextDnsRecreationRepository(
    private val api: NextDnsApi = ApiClient.nextDnsApi,
) {
    private val gson = Gson()

    suspend fun get(profileId: String): ApiResult<ParentalRecreationState> =
        nextDnsApiCall {
            when (val result = api.getParentalControl(profileId).toJsonApiResult()) {
                is ApiResult.Success -> {
                    val data = result.value.getAsJsonObject("data")
                        ?: return@nextDnsApiCall ApiResult.SerializationFailure(
                            IllegalStateException("Missing parental control data")
                        )
                    ApiResult.Success(
                        gson.fromJson(data, ParentalRecreationState::class.java),
                        result.status,
                    )
                }

                is ApiResult.ServerFailure -> result
                is ApiResult.NetworkFailure -> result
                is ApiResult.SerializationFailure -> result
            }
        }

    suspend fun updateSchedule(
        profileId: String,
        schedule: RecreationScheduleDto,
    ): ApiResult<Unit> = nextDnsApiCall {
        api.updateRecreationSchedule(
            profileId,
            UpdateRecreationScheduleRequest(schedule),
        ).toEmptyApiResult()
    }

    suspend fun updateItem(
        profileId: String,
        collection: RecreationItemCollection,
        itemId: String,
        recreation: Boolean,
    ): ApiResult<Unit> = nextDnsApiCall {
        api.updateParentalResource(
            profileId = profileId,
            collection = collection.wireName,
            hexId = itemId.toHexId(),
            request = UpdateParentalResourceRequest(recreation = recreation),
        ).toEmptyApiResult()
    }
}
