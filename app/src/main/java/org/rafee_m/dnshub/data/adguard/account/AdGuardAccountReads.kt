package org.rafee_m.dnshub.data.adguard.account

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardAccountLimitsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardLimitDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.customStates
import org.rafee_m.dnshub.data.adguard.settings.filtersNothing
import org.rafee_m.dnshub.data.adguard.settings.hasCustomListOn
import org.rafee_m.dnshub.data.adguard.settings.toSnapshot
import org.rafee_m.dnshub.domain.ApiResult

// Account-level reads built on the official AdGuard API (docs/API.md §3.3). They are extension functions on
// AdGuardApi, so they work with any AdGuardApi object: an account's own (`ApiClient.adGuardApiFor`) or the sign-in's
// probe for a credential that isn't stored yet (`ApiClient.adGuardProbeApi`). Every call goes through
// `adGuardApiCall`, so no exception reaches the caller (CLAUDE.md §8 "Results").

/**
 * The e-mail of the signed-in login, used to label the account and to recognise the same login added twice.
 *
 * `GET /oapi/v1/user` has it for a password sign-in, but answers `{"email": null}` to an API key [live 2026-12-01];
 * then the `OWNER` entry of `GET /oapi/v1/accounts` (the login's own account) has it as `owner_email`. A success
 * with `null` means AdGuard told us no e-mail at all; the account is then listed as an API-key account.
 */
suspend fun AdGuardApi.signInEmail(): ApiResult<String?> {
    val user = when (val result = adGuardApiCall { getUser().toAdGuardResult() }) {
        is ApiResult.Success -> result
        is ApiResult.ServerFailure -> return result
        is ApiResult.NetworkFailure -> return result
        is ApiResult.SerializationFailure -> return result
    }
    user.value.email.cleanEmail()?.let { return ApiResult.Success(it, user.status) }
    return when (val accounts = adGuardApiCall { getAccounts().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(
            accounts.value.firstOrNull { it.accessLevel == OWNER }?.ownerEmail.cleanEmail(),
            accounts.status,
        )
        // The key worked for /user, so a failing /accounts only costs the label, not the sign-in.
        is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
            ApiResult.Success(null, user.status)
    }
}

/**
 * Every server of the account, the default one first, then by name.
 *
 * `GET /oapi/v2/dns_servers` is paged with a cursor (`navigation.next.page_cursor`); this follows it until there is
 * no next page, but at most [maxPages] pages, so a server that kept sending a cursor couldn't keep the app (and the
 * battery) busy forever. A failing page fails the whole list: a partial list would look complete.
 *
 * When a server uses one of the account's own blocklists, a second read asks whether those work (8 KB): "on" doesn't say so. If that fails, the
 * servers still come, and [AdGuardServer.filtersNothing] is `null` where it would have decided.
 */
suspend fun AdGuardApi.allServers(maxPages: Int = 20): ApiResult<List<AdGuardServer>> {
    val servers = mutableListOf<AdGuardDnsServerDto>()
    var cursor: String? = null
    var lastStatus = 200
    for (page in 0 until maxPages) {
        when (val result = adGuardApiCall { getDnsServers(cursor = cursor).toAdGuardResult() }) {
            is ApiResult.Success -> {
                lastStatus = result.status
                servers += result.value.items.orEmpty()
                cursor = result.value.navigation?.next?.pageCursor?.takeIf(String::isNotBlank) ?: break
            }
            is ApiResult.ServerFailure -> return result
            is ApiResult.NetworkFailure -> return result
            is ApiResult.SerializationFailure -> return result
        }
    }
    val usesOwnLists = servers.any { it.settings?.toSnapshot()?.hasCustomListOn == true }
    val ownLists = if (usesOwnLists) (blocklistCatalog() as? ApiResult.Success)?.value.orEmpty().customStates() else emptyMap()
    val sorted = servers.mapNotNull { it.toServer(ownLists) }.sortedWith(compareByDescending<AdGuardServer> { it.isDefault }.thenBy { it.name.lowercase() })
    return ApiResult.Success(sorted, lastStatus)
}

/**
 * The plan and its limits for the account page. Both requests run **at the same time** (`async` inside
 * `coroutineScope`: if the screen goes away, both are cancelled together), so the page waits for one round trip,
 * not two. The limits are required; the licence is only for owners (`x-required-account-access-level: OWNER`), so
 * its failure just leaves the plan unknown.
 * https://kotlinlang.org/docs/composing-suspending-functions.html#concurrent-using-async
 */
suspend fun AdGuardApi.accountOverview(): ApiResult<AdGuardAccountOverview> = coroutineScope {
    val limitsCall = async { adGuardApiCall { getAccountLimits().toAdGuardResult() } }
    val licenseCall = async { adGuardApiCall { getAccountLicense().toAdGuardResult() } }
    val limits = limitsCall.await()
    val license = licenseCall.await()
    when (limits) {
        is ApiResult.Success -> {
            val plan = (license as? ApiResult.Success)?.value
                ?.let { AdGuardPlan(it.licenseType?.takeIf(String::isNotBlank), it.status?.takeIf(String::isNotBlank)) }
                ?: AdGuardPlan(type = null, status = null)
            val value = limits.value
            ApiResult.Success(
                AdGuardAccountOverview(
                    plan = plan,
                    requests = value.requests.toUsage(),
                    devices = value.devices.toUsage(),
                    servers = value.dnsServers.toUsage(),
                    userRules = value.userRules.toUsage(),
                    accessRules = value.accessRules.toUsage(),
                    dedicatedIpv4 = value.dedicatedIpv4.toUsage(),
                ),
                limits.status,
            )
        }
        is ApiResult.ServerFailure -> limits
        is ApiResult.NetworkFailure -> limits
        is ApiResult.SerializationFailure -> limits
    }
}

/** The month's requests against the plan's limit, in one small request; a success with `null` when AdGuard didn't say. */
suspend fun AdGuardApi.requestUsage(): ApiResult<AdGuardUsage?> =
    when (val limits = adGuardApiCall { getAccountLimits().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(limits.value.requests.toUsage(), limits.status)
        is ApiResult.ServerFailure -> limits
        is ApiResult.NetworkFailure -> limits
        is ApiResult.SerializationFailure -> limits
    }

/** The User rules page's counter. */
suspend fun AdGuardApi.userRulesUsage(): ApiResult<AdGuardRulesUsage> = rulesUsage("user_rules") { it.userRules }

/** The Access page's counter: disallowed clients and domains; allowed clients don't count (live 2026-12-23). */
suspend fun AdGuardApi.accessRulesUsage(): ApiResult<AdGuardRulesUsage> = rulesUsage("access_rules") { it.accessRules }

/**
 * One rule counter, from the same `GET /oapi/v1/account/limits` the account page reads (one request: the server count
 * comes from `dns_servers.used`). A limits answer without the counter is unreadable
 * ([ApiResult.SerializationFailure]), so the page hides it instead of showing "0 of 0".
 */
private suspend fun AdGuardApi.rulesUsage(name: String, pick: (AdGuardAccountLimitsDto) -> AdGuardLimitDto?): ApiResult<AdGuardRulesUsage> =
    when (val limits = adGuardApiCall { getAccountLimits().toAdGuardResult() }) {
        is ApiResult.Success -> pick(limits.value).toUsage()
            ?.let { ApiResult.Success(AdGuardRulesUsage(it, limits.value.dnsServers?.used?.coerceAtLeast(0)), limits.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("account/limits without $name"))
        is ApiResult.ServerFailure -> limits
        is ApiResult.NetworkFailure -> limits
        is ApiResult.SerializationFailure -> limits
    }

private const val OWNER = "OWNER"

private fun String?.cleanEmail(): String? = this?.trim()?.takeIf { '@' in it }

/** `null` for an entry AdGuard sent without an id: nothing could be done with it (open, select, write). */
internal fun AdGuardDnsServerDto.toServer(customLists: Map<String, AdGuardCustomListState> = emptyMap()): AdGuardServer? {
    val id = id?.trim()?.takeIf(String::isNotEmpty) ?: return null
    return AdGuardServer(
        id = id,
        name = name?.trim()?.takeIf(String::isNotEmpty) ?: id,
        isDefault = isDefault == true,
        devicesCount = (devicesCount ?: 0).coerceAtLeast(0),
        protectionEnabled = settings?.protectionEnabled,
        // Nothing said about the settings isn't "filters nothing"; its switch is unknown then too.
        filtersNothing = if (settings == null) false else settings.toSnapshot().filtersNothing(customLists),
        customLists = customLists,
    )
}

internal fun AdGuardLimitDto?.toUsage(): AdGuardUsage? {
    val used = this?.used ?: return null
    val limit = this.limit ?: return null
    return AdGuardUsage(used.coerceAtLeast(0), limit.coerceAtLeast(0))
}
