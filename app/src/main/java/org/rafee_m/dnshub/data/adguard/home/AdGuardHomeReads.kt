package org.rafee_m.dnshub.data.adguard.home

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.deviceDetail
import org.rafee_m.dnshub.data.adguard.device.deviceStatsRows
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.stats.missingPoints
import org.rafee_m.dnshub.data.adguard.stats.points
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

// The reads of the Home tab that no other page has (plan 2026-12-24-adguard-home, Task 2). The website fills its Home with
// `GET /api/v1/dashboard/dns_servers`; the app doesn't use that call: its answer carries the devices' passwords, and the official
// numbers per device, added up by server, are the same (live 2026-12-24, docs/API.md §3.3 "Home, measured").

/** The account's totals with the period before, from the website's call; password sign-ins only. */
suspend fun AdGuardWebApi.homeTotals(span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals> =
    when (val result = adGuardApiCall { getDashboard(span.apiValue).toAdGuardResult() }) {
        is ApiResult.Success -> {
            val time = result.value.time
            time?.combined?.stats.points()?.let { points ->
                ApiResult.Success(
                    AdGuardHomeTotals(
                        stats = AdGuardStats(span, points),
                        companies = time?.combined?.overall?.companies,
                        blockedBefore = time?.before?.blocked,
                        companiesBefore = time?.before?.companies,
                    ),
                    result.status,
                )
            } ?: missingPoints()
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** The same totals from the official API, which has neither the period before nor the companies. */
suspend fun AdGuardApi.homeTotals(span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals> =
    when (val result = adGuardApiCall { getTimeStats(span.apiValue).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.stats.points()?.let { points ->
            ApiResult.Success(AdGuardHomeTotals(AdGuardStats(span, points, wholeHours = span == AdGuardStatsSpan.Hour1)), result.status)
        } ?: missingPoints()
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/**
 * AdGuard's protection switch for the whole account; password sign-ins only. `null` when AdGuard didn't say. The official API doesn't
 * have it, and doesn't show either that it is off.
 */
suspend fun AdGuardWebApi.isAccountProtected(): ApiResult<Boolean?> =
    when (val result = adGuardApiCall { getAccountSettings().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.protectionEnabled, result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** One server's own switch, read alone after it was changed; `null` when AdGuard didn't say. */
suspend fun AdGuardApi.isServerProtected(id: String): ApiResult<Boolean?> = when (val result = serverSettings(id)) {
    is ApiResult.Success -> ApiResult.Success(AdGuardSettingRegistry.serverProtection.read(result.value), result.status)
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}

/** One device's own switch, read alone after it was changed; `null` when AdGuard didn't say. */
suspend fun AdGuardApi.isDeviceProtected(id: String): ApiResult<Boolean?> = when (val result = deviceDetail(id)) {
    is ApiResult.Success -> ApiResult.Success(result.value.device.protectionEnabled, result.status)
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}

/** The requests of every device of the account, by device id. */
suspend fun AdGuardApi.deviceCounts(span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>> =
    when (val result = deviceStatsRows(span.apiValue)) {
        is ApiResult.Success -> ApiResult.Success(
            result.value.mapNotNull { row ->
                val id = row.deviceId?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                id to AdGuardCounts(row.value?.queries ?: 0, row.value?.blocked ?: 0)
            }.toMap(),
            result.status,
        )
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** A server's requests are those of its devices. A server without devices has no entry. */
fun countsByServer(devices: List<AdGuardDevice>, counts: Map<String, AdGuardCounts>): Map<String, AdGuardCounts> = buildMap {
    devices.forEach { device ->
        val server = device.serverId ?: return@forEach
        val count = counts[device.id] ?: return@forEach
        put(server, (get(server) ?: AdGuardCounts(0, 0)) + count)
    }
}
