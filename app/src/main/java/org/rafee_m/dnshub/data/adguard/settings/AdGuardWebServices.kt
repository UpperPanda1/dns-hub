package org.rafee_m.dnshub.data.adguard.settings

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardWebServiceDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebServiceGroupDto
import org.rafee_m.dnshub.domain.ApiResult

// The services Parental control can block (plan 2026-12-19-adguard-parental, Task 3; AdGuard plan §0.13 K5).
//
// Two reads make the Services page: the **catalog** (`GET /oapi/v1/web_services`: id and name; 141 services on
// 2026-12-19, 147 on 2026-12-27) and the server's `parental_control_settings.blocked_services` (the same ids, each on or off).
// The official catalog has no groups; the website's group chips need the private one (password sign-ins, Slice 8b.1).

/**
 * One service of AdGuard's catalog, as the app shows it. Its `icon_svg` is never kept or shown (AG-22, D13).
 *
 * @param group AdGuard's id of its group (`ai`, `streaming`, …); only the website's catalog has it.
 */
data class AdGuardWebService(val id: String, val name: String, val group: String? = null)

/**
 * AdGuard's blockable services. **Reference data that is never sent back** (§0.12 J7), so an entry without id or
 * name is left out; an answer that isn't a list at all is broken, not an empty catalog.
 */
suspend fun AdGuardApi.webServiceCatalog(): ApiResult<List<AdGuardWebService>> =
    when (val result = adGuardApiCall { getWebServices().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.toWebServices(), result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/**
 * The same catalog with the groups, which only the website's own call knows. If that can't be used the official one is, without groups: the
 * page then lacks its chips and nothing else.
 *
 * @param web `null` for an API key, which AdGuard refuses there.
 */
suspend fun AdGuardApi.webServiceCatalog(web: AdGuardWebApi?): ApiResult<List<AdGuardWebService>> {
    if (web == null) return webServiceCatalog()
    val result = adGuardApiCall { web.getWebServices().toAdGuardResult() }
    val services = (result as? ApiResult.Success)?.value?.toGroupedServices().orEmpty()
    return if (services.isEmpty()) webServiceCatalog() else ApiResult.Success(services, 200)
}

private fun List<AdGuardWebServiceGroupDto?>.toGroupedServices(): List<AdGuardWebService> = mapNotNull { dto ->
    val id = dto?.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val name = dto.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    AdGuardWebService(id, name, dto.group?.takeIf { it.isNotBlank() })
}

// Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9), hence the nullable element type.
internal fun List<AdGuardWebServiceDto?>.toWebServices(): List<AdGuardWebService> = mapNotNull { dto ->
    val id = dto?.id?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val name = dto.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
    AdGuardWebService(id, name)
}

/**
 * Blocks or unblocks service [id], as an edit for `editServerList` with `AdGuardSettingRegistry.blockedServices`: it
 * gets the list as AdGuard stores it **now** (the whole catalog, each `{id, enabled}`) and changes only that entry,
 * in place. A service the fresh list lacks (the catalog grew since the read) is added at the end. Every other entry
 * goes back exactly as read (AdGuard replaces the list with what is sent, live 2026-12-18).
 */
fun setServiceBlocked(id: String, blocked: Boolean): (List<AdGuardListEntry>) -> List<AdGuardListEntry> = { fresh ->
    if (fresh.none { it.id == id }) {
        fresh + AdGuardListEntry(id, blocked)
    } else {
        fresh.map { if (it.id == id) it.copy(enabled = blocked) else it }
    }
}
