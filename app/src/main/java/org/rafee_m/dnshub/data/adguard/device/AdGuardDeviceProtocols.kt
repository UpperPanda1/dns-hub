package org.rafee_m.dnshub.data.adguard.device

import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

/** As far back as "last activity" looks, so that the two belong together. */
private const val SPAN = "LAST_DAYS_90"

/** As many devices as the largest plan with a fixed number has. Of more than that, the rest only have no protocol in the list. */
private const val DEVICES = 100

/**
 * The protocol of each device's newest request (`DOT`, `DOH`, …), by device id, for all devices of [serverId] in one request. The official
 * API has it only in the log, one request per device; so this is for a sign-in with e-mail and password, and an API key goes without.
 *
 * AdGuard names a protocol for a device that never sent anything, too (live 2027-01-02): those are left out.
 */
suspend fun AdGuardWebApi.deviceProtocols(serverId: String): ApiResult<Map<String, String>> =
    when (val result = adGuardApiCall { getDevicesInDetail(serverId, SPAN, DEVICES).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.devices?.let { devices ->
            val protocols = devices.mapNotNull { row ->
                val id = row?.device?.id?.takeIf(String::isNotBlank)
                val protocol = row?.activity?.takeIf { !it.lastTime.isNullOrBlank() }?.protocol?.takeIf(String::isNotBlank)
                if (id != null && protocol != null) id to protocol else null
            }
            ApiResult.Success(protocols.toMap(), result.status)
        } ?: ApiResult.SerializationFailure(IllegalStateException("devices_detailed without a list"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
