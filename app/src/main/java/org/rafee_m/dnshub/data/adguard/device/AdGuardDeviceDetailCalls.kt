package org.rafee_m.dnshub.data.adguard.device

import java.net.URI
import java.net.URISyntaxException
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardDeviceSettingsUpdateDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDeviceUpdateDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsAddressesDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebProfileRequestDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardAppleProfile
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileProtocol
import org.rafee_m.dnshub.domain.adguard.adGuardNameError
import org.rafee_m.dnshub.domain.adguard.appleProfileLink

// One device's page on the official AdGuard API (plan 2026-12-13-adguard-devices-and-phone-use, Task 4a; docs/API.md
// §3.3): extension functions on AdGuardApi like the list reads in `AdGuardDeviceReads.kt`, every call through
// `adGuardApiCall`, so no exception reaches the caller (CLAUDE.md §8 "Results").
//
// Facts these rely on [live 2026-12-15, throwaway device]: writes answer 200 with an **empty** body; a re-read shows
// the change; a missing device or server is a 404 (empty, or `{"message","status"}` on GET); a blank name is
// **accepted** and stored as "" — so names are checked here before sending.

/** Stats rows per page; the API allows 1–1000 (default 10). */
private const val STATS_PAGE_SIZE = 100

/** The longest window the official stats offer, so "last activity" covers as much as AdGuard keeps. */
private const val ACTIVITY_TIMESPAN = "LAST_DAYS_90"

/**
 * One device with its encrypted addresses (`GET /oapi/v1/devices/{id}`). A device without an id in the answer is an
 * unreadable answer. The address with a password is read only as an [AdGuardSecretAddress], AdGuard's app deep links never (AG-21).
 */
suspend fun AdGuardApi.deviceDetail(id: String): ApiResult<AdGuardDeviceDetail> =
    when (val result = adGuardApiCall { getDevice(id).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toDevice()
            ?.let { device ->
                ApiResult.Success(AdGuardDeviceDetail(device, result.value.addresses.toAddresses(), result.value.addresses?.dnsOverHttpsWithAuthUrl.secretAddress()), result.status)
            }
            ?: ApiResult.SerializationFailure(IllegalStateException("Device has no id"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** The device's dedicated IPv4 and IPv6 addresses; blank entries are dropped, missing lists are empty. */
suspend fun AdGuardApi.dedicatedAddresses(id: String): ApiResult<AdGuardDedicatedAddresses> =
    when (val result = adGuardApiCall { getDedicatedAddresses(id).toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(
            AdGuardDedicatedAddresses(
                ipv4 = result.value.ipv4.cleaned(),
                ipv6 = result.value.ipv6.cleaned(),
            ),
            result.status,
        )
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/**
 * When each device of server [serverId] (`null`: of the whole account) last sent a request, in epoch milliseconds, over the last 90 days
 * (`GET /oapi/v1/stats/devices?timespan=LAST_DAYS_90&dns_servers=<id>`). A device with no request in that window has
 * **no entry** (AdGuard sends `null`; 0 is treated the same, so the UI never shows 1970). The cursor is followed as in
 * `devicesOf`, at most [maxPages] pages; a failing page fails the read, because a partial map would wrongly say
 * "no activity" for the devices on the missing pages.
 */
suspend fun AdGuardApi.deviceLastActivity(serverId: String?, maxPages: Int = 20): ApiResult<Map<String, Long>> {
    return when (val rows = deviceStatsRows(ACTIVITY_TIMESPAN, serverId, maxPages)) {
        is ApiResult.Success -> {
            val activity = LinkedHashMap<String, Long>()
            rows.value.forEach { row ->
                val deviceId = row.deviceId?.trim()?.takeIf(String::isNotEmpty) ?: return@forEach
                val time = row.lastActivityTimeMillis?.takeIf { it > 0 } ?: return@forEach
                activity.putIfAbsent(deviceId, time)
            }
            ApiResult.Success(activity, rows.status)
        }
        is ApiResult.ServerFailure -> rows
        is ApiResult.NetworkFailure -> rows
        is ApiResult.SerializationFailure -> rows
    }
}

/**
 * Every row of `GET /oapi/v1/stats/devices`, page after page, for one server or ([serverId] `null`) the whole account. A failing page
 * fails the read: half the rows would look like all of them.
 */
internal suspend fun AdGuardApi.deviceStatsRows(
    timespan: String,
    serverId: String? = null,
    maxPages: Int = 20,
): ApiResult<List<AdGuardStatsRowDto>> {
    val rows = mutableListOf<AdGuardStatsRowDto>()
    var cursor: String? = null
    var lastStatus = 200
    for (page in 0 until maxPages) {
        val result = adGuardApiCall {
            getDeviceStats(
                timespan = timespan,
                dnsServerIds = serverId?.let(::listOf),
                limit = STATS_PAGE_SIZE,
                cursor = cursor,
            ).toAdGuardResult()
        }
        when (result) {
            is ApiResult.Success -> {
                lastStatus = result.status
                // Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9).
                val list = result.value.stats as List<AdGuardStatsRowDto?>?
                    ?: return ApiResult.SerializationFailure(IllegalStateException("device statistics without a list"))
                list.filterNotNullTo(rows)
                cursor = result.value.navigation?.next?.pageCursor?.takeIf(String::isNotBlank) ?: break
            }
            is ApiResult.ServerFailure -> return result
            is ApiResult.NetworkFailure -> return result
            is ApiResult.SerializationFailure -> return result
        }
    }
    return ApiResult.Success(rows, lastStatus)
}

/** Turns the device's protection on or off (`PUT /oapi/v1/devices/{id}/settings`, only `protection_enabled`). */
suspend fun AdGuardApi.setDeviceProtection(id: String, enabled: Boolean): ApiResult<Unit> = adGuardApiCall {
    updateDeviceSettings(id, AdGuardDeviceSettingsUpdateDto(protectionEnabled = enabled)).toAdGuardEmptyResult()
}

/**
 * Gives the device an address with a password for DNS-over-HTTPS (`POST …/doh_password`); its other addresses keep working. Asked again
 * while there is one, the password stays the same [live 2026-12-26]. Refused for a device added by a link (400).
 */
suspend fun AdGuardApi.turnDohPasswordOn(id: String): ApiResult<Unit> = adGuardApiCall { enableDohPassword(id).toAdGuardEmptyResult() }

/**
 * The profile that points an iPhone, iPad, Mac or Apple TV at this device. It always holds the **normal** address, also
 * when only the one with a password is recognised [live 2026-12-26]: never offer it then.
 */
suspend fun AdGuardApi.appleProfile(id: String, options: AdGuardAppleProfile): ApiResult<ByteArray> = adGuardApiCall {
    // AdGuard splits a parameter that comes only once at its commas: "Café, 2nd floor" would become two networks that don't exist. Sent twice it stays
    // whole, and the same name twice in the profile does no harm [live 2027-01-01].
    val wifi = options.wifi.singleOrNull()?.takeIf { ',' in it }?.let { listOf(it, it) } ?: options.wifi
    val response = when (options.protocol) {
        AdGuardProfileProtocol.Https -> getDohProfile(id, wifi, options.domains)
        AdGuardProfileProtocol.Tls -> getDotProfile(id, wifi, options.domains)
    }
    when (val result = response.toAdGuardResult()) {
        is ApiResult.Success -> {
            val bytes = result.value.use { it.bytes() }
            if (bytes.isEmpty()) ApiResult.SerializationFailure(IllegalStateException("empty profile")) else ApiResult.Success(bytes, result.status)
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/** The same profile as a link, for whoever is to open it on the other device; only for an account with `hasAdGuardWebApi`. */
suspend fun AdGuardWebApi.appleProfileLink(id: String, options: AdGuardAppleProfile): ApiResult<AdGuardSecretAddress> = adGuardApiCall {
    val protocol = when (options.protocol) {
        AdGuardProfileProtocol.Https -> "DOH"
        AdGuardProfileProtocol.Tls -> "DOT"
    }
    when (val result = createProfileLink(id, AdGuardWebProfileRequestDto(protocol, wifi = options.wifi, domains = options.domains)).toAdGuardResult()) {
        is ApiResult.Success -> appleProfileLink(result.value.link, options.protocol)?.let { ApiResult.Success(AdGuardSecretAddress(it), result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("mobile_config/download_link without a link the app knows"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/** Takes the password away (`DELETE …/doh_password`), and with it "Deny other protocols". Addresses given out keep working, filtered. */
suspend fun AdGuardApi.turnDohPasswordOff(id: String): ApiResult<Unit> = adGuardApiCall { disableDohPassword(id).toAdGuardEmptyResult() }

/** A new password (`PUT …/doh_password/reset`). After up to 15 seconds the old address is answered **unfiltered, without an error**. */
suspend fun AdGuardApi.renewDohPassword(id: String): ApiResult<Unit> = adGuardApiCall { resetDohPassword(id).toAdGuardEmptyResult() }

/**
 * "Deny other protocols" (`PUT /oapi/v1/devices/{id}/settings`, only `detect_doh_auth_only`). AdGuard refuses to switch it on for a
 * device without a DoH password (400) [live 2026-12-26].
 */
suspend fun AdGuardApi.setDohPasswordOnly(id: String, only: Boolean): ApiResult<Unit> = adGuardApiCall {
    updateDeviceSettings(id, AdGuardDeviceSettingsUpdateDto(detectDohAuthOnly = only)).toAdGuardEmptyResult()
}

/**
 * Sends one [change] (`PUT /oapi/v1/devices/{id}`); only its field is in the body, because Gson leaves out `null`
 * fields. A name AdGuard shouldn't get (blank, or over 64 characters) is never sent: the answer is then a
 * [ApiResult.SerializationFailure] without a request, a programming error the ViewModel's own check prevents.
 */
suspend fun AdGuardApi.changeDevice(id: String, change: AdGuardDeviceChange): ApiResult<Unit> {
    val body = when (change) {
        is AdGuardDeviceChange.Name -> {
            if (adGuardNameError(change.name) != null) {
                return ApiResult.SerializationFailure(IllegalArgumentException("Device name must be 1–64 characters"))
            }
            AdGuardDeviceUpdateDto(name = change.name.trim())
        }
        is AdGuardDeviceChange.Type -> AdGuardDeviceUpdateDto(deviceType = change.type.apiValue)
        is AdGuardDeviceChange.Server -> AdGuardDeviceUpdateDto(dnsServerId = change.serverId)
    }
    return adGuardApiCall { updateDevice(id, body).toAdGuardEmptyResult() }
}

/** Removes the device (`DELETE /oapi/v1/devices/{id}`); only on the user's confirmed tap (screens design §4.6). */
suspend fun AdGuardApi.removeDevice(id: String): ApiResult<Unit> = adGuardApiCall {
    deleteDevice(id).toAdGuardEmptyResult()
}

private fun AdGuardDnsAddressesDto?.toAddresses() = AdGuardDeviceAddresses(
    dnsOverTls = this?.dnsOverTlsUrl.plainAddress("tls"),
    dnsOverHttps = this?.dnsOverHttpsUrl.plainAddress("https"),
    dnsOverQuic = this?.dnsOverQuicUrl.plainAddress("quic"),
)

/**
 * The address if it is a plain `<scheme>://host…` URL, else `null`. A login inside it (`user:password@`, the form the
 * DoH-with-authentication address takes) is refused, so a password can never reach the screen or the clipboard
 * through these fields even if AdGuard put one there (AG-21).
 */
private fun String?.plainAddress(scheme: String): String? {
    val value = this?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val uri = try {
        URI(value)
    } catch (_: URISyntaxException) {
        return null
    }
    val ok = uri.scheme.equals(scheme, ignoreCase = true) && !uri.host.isNullOrBlank() && uri.rawUserInfo == null
    return value.takeIf { ok }
}

private fun List<String?>?.cleaned(): List<String> =
    orEmpty().mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct()
