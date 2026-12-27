package org.rafee_m.dnshub.data.adguard.settings

import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebFilteringInfoDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.adGuardLogResult

/** Every status AdGuard's answers have. `UNKNOWN` isn't among them: it says that AdGuard doesn't know, not that nothing blocks the name. */
private val STATUSES = setOf("NONE", "REQUEST_BLOCKED", "RESPONSE_BLOCKED", "REQUEST_ALLOWED", "RESPONSE_ALLOWED", "MODIFIED")

/**
 * What device [deviceId]'s server does with [domain], without a DNS request: nothing of it is in the log or counted.
 *
 * Only for a sign-in with e-mail and password; the official API has no such call. AdGuard needs up to about 20 seconds to know of a
 * change, for a new custom blocklist some minutes, and doesn't see a block through another name the site leads to (docs/API.md §3.5).
 */
suspend fun AdGuardWebApi.checkDomain(deviceId: String, domain: String): ApiResult<AdGuardDomainCheck> =
    when (val result = adGuardApiCall { getFilteringInfo(deviceId, domain).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toCheck()
            ?.let { ApiResult.Success(it, result.status) }
            // The log shows a status it doesn't know as "processed". Here that would be the promise that nothing blocks the name.
            ?: ApiResult.SerializationFailure(IllegalStateException("filtering_info without a known action_status"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

private fun AdGuardWebFilteringInfoDto.toCheck(): AdGuardDomainCheck? {
    if (status !in STATUSES) return null
    val source = AdGuardLogSource.fromApi(source)
    return AdGuardDomainCheck(
        result = adGuardLogResult(status, source),
        source = source,
        blocklistId = filterId?.ifBlank { null },
        rule = rule?.ifBlank { null },
        serviceId = serviceId?.ifBlank { null },
        categoryId = categoryId?.ifBlank { null },
    )
}
