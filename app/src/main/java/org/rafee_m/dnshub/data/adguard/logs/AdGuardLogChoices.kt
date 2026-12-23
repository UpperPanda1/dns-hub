package org.rafee_m.dnshub.data.adguard.logs

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardCategoryStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

// What the Logs tab's filters offer (plan 2026-12-23-adguard-log-filters, Task 2). The website asks its own `…/selector`
// calls for this; these give the same choices in lighter answers (docs/API.md §3.3). All counts are of the last 90 days for
// the given servers (F6); an empty server list means all servers.

/**
 * One choice of a filter.
 *
 * @param id what the log is asked with.
 * @param name AdGuard's name; `null` where the app has its own words (countries, types).
 * @param requests how many requests it had; `null` when AdGuard didn't say.
 */
data class AdGuardLogChoice(val id: String, val name: String? = null, val requests: Long? = null)

/**
 * These choices plus the [chosen] ones that are missing (ids with their names): a country without requests in the last 90 days, or
 * a removed device, must stay visible while it is ticked, or it couldn't be unticked.
 */
fun List<AdGuardLogChoice>.withChosen(chosen: Map<String, String?>): List<AdGuardLogChoice> {
    val shown = mapTo(HashSet()) { it.id }
    return this + chosen.filterKeys { it !in shown }.map { (id, name) -> AdGuardLogChoice(id, name) }
}

private const val CHOICES_TIMESPAN = "LAST_DAYS_90"

/** The most one answer holds; more countries than exist, and more companies than anyone scrolls through. */
private const val CHOICES_LIMIT = 1000

/** How the log's filter calls a destination AdGuard doesn't know; its rows and statistics say `""` (live 2026-12-23). */
private const val UNKNOWN_COUNTRY = "UNKNOWN_COUNTRY"

/** Destination countries by code, most requests first. */
suspend fun AdGuardApi.logCountries(serverIds: List<String>): ApiResult<List<AdGuardLogChoice>> {
    val result = adGuardApiCall {
        getCountryStats(timespan = CHOICES_TIMESPAN, dnsServerIds = serverIds.ifEmpty { null }, limit = CHOICES_LIMIT).toAdGuardResult()
    }
    return result.choices { page ->
        // Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9), here and below.
        (page.stats as List<AdGuardStatsRowDto?>?)?.mapNotNull { row ->
            val code = row?.country ?: return@mapNotNull null
            AdGuardLogChoice(id = code.trim().ifEmpty { UNKNOWN_COUNTRY }, requests = row.value?.queries)
        }
    }
}

/** Request types (`ADS`, `TRACKERS`, …), most requests first. */
suspend fun AdGuardApi.logContents(serverIds: List<String>): ApiResult<List<AdGuardLogChoice>> {
    val result = adGuardApiCall {
        getCategoryStats(timespan = CHOICES_TIMESPAN, dnsServerIds = serverIds.ifEmpty { null }).toAdGuardResult()
    }
    return result.choices { page ->
        (page.stats as List<AdGuardCategoryStatsRowDto?>?)?.mapNotNull { row -> row?.categoryType?.let { AdGuardLogChoice(id = it, requests = row.queries) } }
    }
}

/**
 * Companies, most requests first; password sign-ins only. One **without a name is left out**: both logs ignore its id and answer
 * with every request, so choosing it would look like a filter and be none (live 2026-12-23).
 */
suspend fun AdGuardWebApi.logCompanies(serverIds: List<String>): ApiResult<List<AdGuardLogChoice>> {
    val result = adGuardApiCall {
        getCompanies(timespan = CHOICES_TIMESPAN, dnsServerIds = serverIds.ifEmpty { null }, limit = CHOICES_LIMIT).toAdGuardResult()
    }
    return result.choices { page ->
        page.companies?.mapNotNull { row ->
            val id = row?.company?.id?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            val name = row.company.name?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            AdGuardLogChoice(id, name, row.stats?.queries)
        }
    }
}

/** Whether AdGuard logs this account's requests at all; password sign-ins only. `null` when it didn't say. */
suspend fun AdGuardWebApi.isLoggingOn(): ApiResult<Boolean?> =
    when (val result = adGuardApiCall { getAccountSettings().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.queryLog?.enabled, result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** Each id once, most requests first; an answer without a list is broken, not "no choices". */
private fun <T> ApiResult<T>.choices(read: (T) -> List<AdGuardLogChoice>?): ApiResult<List<AdGuardLogChoice>> = when (this) {
    is ApiResult.Success -> read(value)
        ?.distinctBy { it.id }
        ?.sortedByDescending { it.requests ?: 0 }
        ?.let { ApiResult.Success(it, status) }
        ?: ApiResult.SerializationFailure(IllegalStateException("no list of choices"))
    is ApiResult.ServerFailure -> this
    is ApiResult.NetworkFailure -> this
    is ApiResult.SerializationFailure -> this
}
