package org.rafee_m.dnshub.data.adguard.stats

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsPageDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.logs.nextCursor
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebCompaniesDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebCompanyTypesDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanyTypes
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.sortedFor
import retrofit2.Response

// The lists behind two cards of the Stats tab (plan 2026-12-24-adguard-companies-destinations, Task 2). AdGuard gives up to 1,000
// rows per answer, and 90 days had 316 companies, so a list is read completely and sorted on the phone: another order asks
// nothing, and works with an API key too.

/** AdGuard refuses more (400). */
private const val PAGE_ROWS = 1000

/** So a server that kept sending a next page couldn't keep the app (and its user) waiting forever. */
private const val MAX_PAGES = 5

/** The website's Companies page; password sign-ins only. */
suspend fun AdGuardWebApi.companies(query: AdGuardStatsQuery): ApiResult<AdGuardCompanies> {
    val result = allPages<AdGuardWebCompaniesDto>(next = { it.pages?.nextCursor() }, isList = { it.companies != null }) { cursor ->
        getCompanies(
            timespan = query.span.apiValue,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.forWebsite().orAll(),
            limit = PAGE_ROWS,
            cursor = cursor,
        )
    }
    return result.then { read ->
        val first = read.pages.first()
        val rows = read.pages.flatMap { it.rows() }
        // The website's two top companies skip those without a name, so they can contradict the list below them (live 2026-12-24).
        fun AdGuardWebCompanyTypesDto?.ifFirst(sort: AdGuardCompanySort) = this?.types()?.takeIf { it.id == rows.sortedFor(sort).firstOrNull()?.id }
        AdGuardCompanies(
            rows = rows,
            topRequested = first.topRequested.ifFirst(AdGuardCompanySort.Requests),
            topBlocked = first.topBlocked.ifFirst(AdGuardCompanySort.Blocked),
            complete = read.complete,
        )
    }
}

/**
 * The same rows from the official API, which has no ids and no request types.
 *
 * @param siteOf names a company AdGuard has no name for by its busiest domain; may read a file.
 */
suspend fun AdGuardApi.companies(query: AdGuardStatsQuery, siteOf: (String) -> String): ApiResult<AdGuardCompanies> = coroutineScope {
    val since = async { since(query) }
    val result = allPages<AdGuardStatsPageDto>(next = { it.navigation?.next?.pageCursor }, isList = { it.stats != null }) { cursor ->
        getCompanyDetailedStats(
            query.span.apiValue,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.orAll(),
            limit = PAGE_ROWS,
            cursor = cursor,
        )
    }
    result.then { read ->
        AdGuardCompanies(rows = read.pages.flatMap { it.companies(siteOf) }, complete = read.complete, sinceMillis = since.await())
    }
}

/** For both kinds of sign-in: the website's own call for its map misses a third of the requests (live 2026-12-24). */
suspend fun AdGuardApi.destinations(query: AdGuardStatsQuery): ApiResult<AdGuardDestinations> = coroutineScope {
    val since = async { since(query) }
    val result = allPages<AdGuardStatsPageDto>(next = { it.navigation?.next?.pageCursor }, isList = { it.stats != null }) { cursor ->
        countryStats(query, PAGE_ROWS, cursor)
    }
    result.then { read ->
        AdGuardDestinations(rows = read.pages.flatMap { it.countries().orEmpty() }, complete = read.complete, sinceMillis = since.await())
    }
}

/** The official "Last hour" starts at a full clock hour; only the requests over time say at which. `null` for other periods and if unknown. */
private suspend fun AdGuardApi.since(query: AdGuardStatsQuery): Long? =
    if (query.span != AdGuardStatsSpan.Hour1) null else read { getTimeStats(query.span.apiValue) }.orNull()?.stats.points()?.firstOrNull()?.startMillis

// --- pages ---

private class Pages<T>(val pages: List<T>, val complete: Boolean)

/**
 * Follows the next pages. A first page that fails is the answer; a later one only ends the list early, [Pages.complete] says so.
 *
 * @param isList whether an answer has the list at all; one without is broken, not empty.
 */
private suspend fun <T : Any> allPages(
    next: (T) -> String?,
    isList: (T) -> Boolean,
    read: suspend (cursor: String?) -> Response<T>,
): ApiResult<Pages<T>> {
    val pages = mutableListOf<T>()
    var cursor: String? = null
    while (true) {
        val result = adGuardApiCall { read(cursor).toAdGuardResult() }
        val page = (result as? ApiResult.Success)?.value?.takeIf(isList)
        if (page == null) {
            if (pages.isNotEmpty()) return ApiResult.Success(Pages(pages, complete = false), 200)
            return when (result) {
                is ApiResult.Success -> ApiResult.SerializationFailure(IllegalStateException("statistics without their list"))
                is ApiResult.ServerFailure -> result
                is ApiResult.NetworkFailure -> result
                is ApiResult.SerializationFailure -> result
            }
        }
        pages += page
        cursor = next(page)?.takeIf(String::isNotBlank) ?: return ApiResult.Success(Pages(pages, complete = true), 200)
        if (pages.size == MAX_PAGES) return ApiResult.Success(Pages(pages, complete = false), 200)
    }
}

private inline fun <T, R> ApiResult<T>.then(change: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(change(value), status)
    is ApiResult.ServerFailure -> this
    is ApiResult.NetworkFailure -> this
    is ApiResult.SerializationFailure -> this
}

// --- one row each: also one without any name, or the rows wouldn't add up to the total ---

private fun AdGuardWebCompaniesDto.rows(): List<AdGuardCompany> = companies.orEmpty().filterNotNull().map { row ->
    AdGuardCompany(
        id = row.company?.id.clean(),
        name = row.company?.name.clean(),
        requests = row.stats?.queries ?: 0,
        blocked = row.stats?.blocked ?: 0,
        domains = row.domainsCount ?: 0,
        topDomain = row.topQueriesDomain.clean(),
        topBlockedDomain = row.topBlockedDomain.clean(),
    )
}

private fun AdGuardWebCompanyTypesDto.types(): AdGuardCompanyTypes? {
    val contents = types?.contents()?.takeIf { it.isNotEmpty() } ?: return null
    val id = company?.id.clean()
    val name = company?.name.clean()
    return if (id == null && name == null) null else AdGuardCompanyTypes(id, name, contents)
}

private fun AdGuardStatsPageDto.companies(siteOf: (String) -> String): List<AdGuardCompany> =
    // Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9).
    (stats as List<AdGuardStatsRowDto?>?).orEmpty().filterNotNull().map { row ->
        val name = row.companyName.clean()
        val topDomain = row.topQueriesDomain.clean()
        AdGuardCompany(
            id = if (name == null) topDomain?.let(siteOf) else null,
            name = name,
            requests = row.value?.queries ?: 0,
            blocked = row.value?.blocked ?: 0,
            domains = row.domainsCount ?: 0,
            topDomain = topDomain,
            topBlockedDomain = row.topBlockedDomain.clean(),
        )
    }
