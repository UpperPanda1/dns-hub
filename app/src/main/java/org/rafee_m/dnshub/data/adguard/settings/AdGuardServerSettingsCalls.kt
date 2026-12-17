package org.rafee_m.dnshub.data.adguard.settings

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.domain.ApiResult

// A server's settings on the official AdGuard API (docs/API.md §3.5), as extension functions on AdGuardApi like the
// device calls; every call through `adGuardApiCall`, so no exception reaches the caller (CLAUDE.md §8 "Results").

/** Every registry setting of server [serverId] (`GET /oapi/v1/dns_servers/{id}/settings`); a 404 = server gone. */
suspend fun AdGuardApi.serverSettings(serverId: String): ApiResult<Map<AdGuardSettingId, Boolean?>> =
    when (val result = adGuardApiCall { getDnsServerSettings(serverId).toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(AdGuardSettingRegistry.read(result.value), result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/**
 * Sets one setting (`PUT /oapi/v1/dns_servers/{id}/settings` with only that field). AdGuard answers 200 with no body;
 * the status alone is not trusted (docs/API.md §3.5), so callers read the settings again and show that.
 */
suspend fun AdGuardApi.setServerSetting(serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> =
    adGuardApiCall { updateDnsServerSettings(serverId, setting.body(value)).toAdGuardEmptyResult() }
