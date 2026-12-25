package org.rafee_m.dnshub.data.adguard.account

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerCreateDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerUpdateDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.domain.ApiResult

// Creating, renaming and deleting a server (plan 2026-12-25-adguard-servers, Task 3). AdGuard also answers 200 to a rename that changed
// nothing, so callers read the list again and believe that (docs/API.md §3.5 "Servers, measured").

/** A new server with AdGuard's default settings. [name] is already cleaned and checked. */
suspend fun AdGuardApi.createServer(name: String): ApiResult<AdGuardServer> =
    when (val result = adGuardApiCall { createDnsServer(AdGuardDnsServerCreateDto(name)).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toServer()?.let { ApiResult.Success(it, result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("a new server without an id"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

suspend fun AdGuardApi.renameServer(id: String, name: String): ApiResult<Unit> =
    adGuardApiCall { renameDnsServer(id, AdGuardDnsServerUpdateDto(name)).toAdGuardEmptyResult() }

/**
 * Deletes a server; never the default one. Move its devices away **first** (`changeDevice`). AdGuard moves those that are left to the
 * default server only by name: about 15 seconds later their addresses answer without any filtering, while the API shows them there with
 * protection on (live 2026-12-25). Devices added by a link can't be moved; they are deleted.
 */
suspend fun AdGuardApi.deleteServer(id: String): ApiResult<Unit> = adGuardApiCall { deleteDnsServer(id).toAdGuardEmptyResult() }

/** "Servers: 1 of 2"; `null` when AdGuard didn't say. */
suspend fun AdGuardApi.serverUsage(): ApiResult<AdGuardUsage?> = when (val limits = adGuardApiCall { getAccountLimits().toAdGuardResult() }) {
    is ApiResult.Success -> ApiResult.Success(limits.value.dnsServers.toUsage(), limits.status)
    is ApiResult.ServerFailure -> limits
    is ApiResult.NetworkFailure -> limits
    is ApiResult.SerializationFailure -> limits
}
