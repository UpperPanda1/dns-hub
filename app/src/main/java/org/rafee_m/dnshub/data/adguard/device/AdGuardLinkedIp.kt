package org.rafee_m.dnshub.data.adguard.device

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.time.Instant
import java.time.format.DateTimeParseException
import org.rafee_m.dnshub.data.adguard.api.AdGuardErrorParser
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardDdnsAnswerDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardLinkIpApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebDdnsDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebDeviceDto
import org.rafee_m.dnshub.data.network.ADGUARD_LINK_BASE_URL
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.domain.adguard.addressUse
import retrofit2.Response

// A device that is recognized by the address of its home connection (plan 2026-12-31-adguard-linked-ip, Task 1; docs/API.md §3.9 "Linked IP and
// DDNS, measured"). Private calls, so only for a sign-in with e-mail and password.

/**
 * What links an address to one device: its id and a token. A secret (AG-21), for it needs no sign-in and stays the same after unlinking.
 *
 * Only [forScripts] gives it away, for the clipboard after a tap.
 */
class AdGuardIpLink internal constructor(internal val deviceId: String, internal val token: String) {
    /** For a router or a script that links a new address by itself: opening it links. */
    fun forScripts(): AdGuardSecretAddress = AdGuardSecretAddress("${ADGUARD_LINK_BASE_URL}linkip/$deviceId/$token")

    override fun equals(other: Any?): Boolean = other is AdGuardIpLink && other.deviceId == deviceId && other.token == token
    override fun hashCode(): Int = 31 * deviceId.hashCode() + token.hashCode()
    override fun toString(): String = "AdGuardIpLink(****)"
}

/**
 * @param address the linked address; `null` = none.
 * @param link [ddnsLink] `null` when AdGuard sent none, or one the app doesn't know: then nothing can be linked from here.
 * @param ddnsId says which of the account's names is this device's ([ddnsName]); `null` = it has none.
 * @param dnsServers what to enter on the TV or router: AdGuard's shared IPv4 servers, which tell devices apart by the linked address.
 * @param dohPasswordOnly "Deny other protocols"; `null` when AdGuard didn't say.
 */
data class AdGuardLinkedDevice(
    val id: String,
    val name: String,
    val address: String?,
    val link: AdGuardIpLink?,
    val ddnsLink: AdGuardIpLink?,
    val ddnsId: Long?,
    val dnsServers: List<String>,
    val dohPasswordOnly: Boolean?,
)

/**
 * A name that always points to the home; AdGuard looks it up from time to time and links its address.
 *
 * @param failed the last look found no address that could be linked.
 */
data class AdGuardDdns(val name: String, val updatedMillis: Long?, val failed: Boolean)

/** Everything the page shows about the device, in one request. */
suspend fun AdGuardWebApi.linkedDevice(id: String): ApiResult<AdGuardLinkedDevice> =
    when (val result = adGuardApiCall { getDevice(id).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.takeIf { it.id?.trim() == id }?.toLinkedDevice(id)
            ?.let { ApiResult.Success(it, result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("devices/{id} about another device"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

private fun AdGuardWebDeviceDto.toLinkedDevice(id: String) = AdGuardLinkedDevice(
    id = id,
    name = name?.trim()?.takeIf(String::isNotEmpty) ?: id,
    address = linkedIp?.trim()?.takeIf(String::isNotEmpty),
    link = ipLink(linkPath, prefix = "/linkip/$id/", suffix = "", id),
    ddnsLink = ipLink(ddnsPath, prefix = "/ddns/$id/", suffix = "/", id),
    ddnsId = ddnsId,
    dnsServers = addresses?.ipAddresses.orEmpty()
        .mapNotNull { entry -> entry?.ipAddress?.trim()?.takeIf { entry.type == "V4" && it.isNotEmpty() } }.distinct(),
    dohPasswordOnly = settings?.detectDohAuthOnly,
)

/**
 * The token, when the path is exactly the one expected for this device. It comes from an answer, and the app sends a request that changes something to
 * whatever it says: so no other device, no other host, nothing behind it.
 */
private fun ipLink(path: String?, prefix: String, suffix: String, deviceId: String): AdGuardIpLink? {
    if (path == null || !path.startsWith(prefix) || !path.endsWith(suffix) || path.length <= prefix.length + suffix.length) return null
    val token = path.substring(prefix.length, path.length - suffix.length)
    return AdGuardIpLink(deviceId, token).takeIf { token.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
}

/** The address AdGuard sees this phone come from. Without one there is nothing to link, whatever the status says. */
suspend fun AdGuardLinkIpApi.connection(link: AdGuardIpLink): ApiResult<AdGuardConnection> =
    when (val result = adGuardApiCall { getStatus(link.deviceId, link.token).toAdGuardResult() }) {
        is ApiResult.Success -> {
            val address = result.value.address?.trim().orEmpty()
            val use = if (address.isEmpty()) AdGuardAddressUse.Unknown else addressUse(result.value.status, result.value.deviceName)
            ApiResult.Success(AdGuardConnection(address, use), result.status)
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** Links the address this request comes from, which needn't be the one [connection] said a moment ago: read the device again. */
suspend fun AdGuardLinkIpApi.linkHere(link: AdGuardIpLink): ApiResult<Unit> =
    adGuardApiCall { postLink(link.deviceId, link.token).toAdGuardEmptyResult() }

/** Takes the address away, and the DDNS name with it. */
suspend fun AdGuardWebApi.unlinkIpOf(deviceId: String): ApiResult<Unit> = adGuardApiCall { deleteLinkedIp(deviceId).toAdGuardEmptyResult() }

/** The name with this id among those of the account; a success with `null` when it isn't there. */
suspend fun AdGuardWebApi.ddnsName(id: Long): ApiResult<AdGuardDdns?> =
    when (val result = adGuardApiCall { getDdns().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.firstOrNull { it?.id == id }?.toDdns(), result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

private fun AdGuardWebDdnsDto.toDdns(): AdGuardDdns? {
    val name = name?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val millis = try {
        updated?.let { Instant.parse(it).toEpochMilli() }
    } catch (_: DateTimeParseException) {
        null
    }
    return AdGuardDdns(name, millis, failed = status != null && status != DDNS_SUCCESS)
}

/** Gives the device the name [name] (ASCII, checked before) and links its address. An older name is replaced. */
suspend fun AdGuardLinkIpApi.setDdns(link: AdGuardIpLink, name: String): ApiResult<Unit> = adGuardApiCall { postDdns(link.deviceId, link.token, name).toDdnsResult() }

/** AdGuard looks the name up now. */
suspend fun AdGuardWebApi.updateDdnsOf(deviceId: String): ApiResult<Unit> = adGuardApiCall { postDdnsUpdate(deviceId).toAdGuardEmptyResult() }

/** The name goes, the address stays linked. */
suspend fun AdGuardWebApi.removeDdnsOf(deviceId: String): ApiResult<Unit> = adGuardApiCall { deleteDdns(deviceId).toAdGuardEmptyResult() }

private const val DDNS_SUCCESS = "SUCCESS"

/** "Not resolvable" is also the answer for a name that exists but belongs to somebody else, and `BAD_REQUEST` that for an IP address. */
private val NAME_REFUSED = setOf("IP_ADDRESS_NOT_RESOLVABLE", "IP_ADDRESS_MISMATCH", "BAD_REQUEST")

/** AdGuard had something against the name itself, so that another one may do. */
fun ApiResult<*>.isDdnsNameRefused(): Boolean = this is ApiResult.ServerFailure && problems.any { it.code in NAME_REFUSED }

/** This host says why in a `status` of its own, where the others have an `error_code`. */
private fun Response<AdGuardDdnsAnswerDto>.toDdnsResult(): ApiResult<Unit> {
    if (isSuccessful) {
        val status = body()?.status
        return if (status == null || status == DDNS_SUCCESS) ApiResult.Success(Unit, code()) else ApiResult.ServerFailure(code(), listOf(ApiProblem(status)))
    }
    val text = errorBody()?.string()
    val problems = AdGuardErrorParser.parse(text).ifEmpty { listOfNotNull(ddnsStatus(text)?.let { ApiProblem(it) }) }
    return ApiResult.ServerFailure(code(), problems)
}

private fun ddnsStatus(body: String?): String? = try {
    val status = body?.takeIf(String::isNotBlank)?.let(JsonParser::parseString)?.takeIf { it.isJsonObject }?.asJsonObject?.get("status")
    status?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
} catch (_: JsonParseException) {
    null
}
