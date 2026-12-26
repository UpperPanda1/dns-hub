package org.rafee_m.dnshub.data.adguard.device

import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardDeviceCreateDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDeviceDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.adGuardNameError

// Device reads and "Add device" on the official AdGuard API (docs/API.md §3.3), built like the account reads in
// `AdGuardAccountReads.kt`: extension functions on AdGuardApi, every call through `adGuardApiCall`, so no exception
// reaches the caller (CLAUDE.md §8 "Results").

/** Devices per page: the API allows 1–1000 and sends 10 when asked for nothing (docs/API.md §3.3). */
private const val DEVICES_PAGE_SIZE = 100

/**
 * The devices of server [serverId], sorted by name (case ignored), then id.
 *
 * `GET /oapi/v2/devices?dns_servers=<id>` is paged with a cursor (`navigation.next.page_cursor`); this follows it as
 * `allServers` does, at most [maxPages] pages, and a failing page fails the whole list, because a partial list would
 * look complete. A device without an id is skipped (nothing could be done with it), one sent twice is kept once,
 * and one that names **another** server is left out, so a filter AdGuard ignored can't show another server's
 * devices here.
 */
suspend fun AdGuardApi.devicesOf(serverId: String, maxPages: Int = 20): ApiResult<List<AdGuardDevice>> =
    devicesOf(listOf(serverId), maxPages)

/** The devices of several servers, or of every server for an empty list; the same rules as for one. */
suspend fun AdGuardApi.devicesOf(serverIds: List<String>, maxPages: Int = 20): ApiResult<List<AdGuardDevice>> {
    val devices = LinkedHashMap<String, AdGuardDevice>()
    var cursor: String? = null
    var lastStatus = 200
    for (page in 0 until maxPages) {
        val result = adGuardApiCall {
            getDevices(dnsServerIds = serverIds.ifEmpty { null }, cursor = cursor, limit = DEVICES_PAGE_SIZE).toAdGuardResult()
        }
        when (result) {
            is ApiResult.Success -> {
                lastStatus = result.status
                result.value.items.orEmpty()
                    .mapNotNull { it.toDevice() }
                    .filter { serverIds.isEmpty() || it.serverId == null || it.serverId in serverIds }
                    .forEach { devices.putIfAbsent(it.id, it) }
                cursor = result.value.navigation?.next?.pageCursor?.takeIf(String::isNotBlank) ?: break
            }
            is ApiResult.ServerFailure -> return result
            is ApiResult.NetworkFailure -> return result
            is ApiResult.SerializationFailure -> return result
        }
    }
    val sorted = devices.values.sortedWith(compareBy<AdGuardDevice> { it.name.lowercase() }.thenBy { it.id })
    return ApiResult.Success(sorted, lastStatus)
}

/**
 * Adds a device named [name] (trimmed) of [type] to server [serverId] (`POST /oapi/v1/devices`, ADMIN). Only called
 * on the user's explicit "Add" (screens design §4.6). A name the API would refuse for its length is never sent:
 * the answer is then a [ApiResult.SerializationFailure] without a request, a programming error the ViewModel's own
 * check prevents.
 */
suspend fun AdGuardApi.createDevice(
    name: String,
    type: AdGuardDeviceType,
    serverId: String,
): ApiResult<AdGuardDevice> {
    if (adGuardNameError(name) != null) {
        return ApiResult.SerializationFailure(IllegalArgumentException("Device name must be 1–64 characters"))
    }
    val body = AdGuardDeviceCreateDto(name = name.trim(), deviceType = type.apiValue, dnsServerId = serverId)
    return when (val result = adGuardApiCall { createDevice(body).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toDevice()
            ?.let { ApiResult.Success(it, result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("Added device has no id"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/**
 * The plan's device usage (`GET /oapi/v1/account/limits` → `devices`), read just before "Add device" asks AdGuard,
 * so a full plan gets its message without a refused request. `null` inside a success: AdGuard sent no device limit.
 */
suspend fun AdGuardApi.deviceUsage(): ApiResult<AdGuardUsage?> =
    when (val result = adGuardApiCall { getAccountLimits().toAdGuardResult() }) {
        is ApiResult.Success -> {
            val devices = result.value.devices
            val used = devices?.used
            val limit = devices?.limit
            val usage = if (used != null && limit != null) {
                AdGuardUsage(used.coerceAtLeast(0), limit.coerceAtLeast(0))
            } else {
                null
            }
            ApiResult.Success(usage, result.status)
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** `null` for an entry without an id. The `*_with_auth_url` addresses are not read (screens design §4.5). */
internal fun AdGuardDeviceDto.toDevice(): AdGuardDevice? {
    val id = id?.trim()?.takeIf(String::isNotEmpty) ?: return null
    return AdGuardDevice(
        id = id,
        name = name?.trim()?.takeIf(String::isNotEmpty) ?: id,
        type = AdGuardDeviceType.fromApi(deviceType),
        serverId = dnsServerId?.trim()?.takeIf(String::isNotEmpty),
        protectionEnabled = settings?.protectionEnabled,
        privateDnsHost = adGuardPrivateDnsHostname(addresses?.dnsOverTlsUrl),
        dohPassword = settings?.dohAuthEnabled,
        dohPasswordOnly = settings?.detectDohAuthOnly,
    )
}
