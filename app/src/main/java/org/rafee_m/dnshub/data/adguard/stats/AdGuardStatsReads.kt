package org.rafee_m.dnshub.data.adguard.stats

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardBlockedByRowDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardBlockedByStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardCategoryStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardCategoryStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsPageDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsRowDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardTimePointDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebClientListDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebCompaniesDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebCompanyListDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsBlocked
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsClient
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import retrofit2.Response

// The statistics of the Stats tab from either of its two sources (plan 2026-12-23-adguard-stats, Task 3; D23): the website's own
// call, which fills the whole page at once, or seven official ones, for API keys and when the first fails. Both give the same
// numbers, except for the last hour, where the official calls count whole clock hours (docs/API.md §3.3).
//
// Two lists of the website's call are wrong, though its totals are right (live 2026-12-24): its companies lack those without a name,
// its countries aren't exact. [websiteStats] reads these two where they are complete.

/** Rows per card, as on the website, whose call always sends five. */
private const val ROWS = 5

/** A country code no country has. See [forWebsite]. */
private const val NO_COUNTRY = "ZZ"

/**
 * "Unknown destination" as the **only** country makes the website's call answer with nearly everything (6,729 requests instead
 * of 435). With any second country it is right, so one that never occurs goes along (live 2026-12-23).
 */
internal fun List<String>.forWebsite(): List<String> = if (this == listOf(UNKNOWN_COUNTRY)) this + NO_COUNTRY else this

/** Retrofit leaves a `null` parameter out: all of them. */
internal fun List<String>.orAll(): List<String>? = takeIf { it.isNotEmpty() }

/**
 * The Stats tab of a password sign-in: the website's page, with the companies of its Companies page and the official destinations. All three
 * are asked at the same time. A list that fails leaves the website's own card: not quite right is better than none.
 */
suspend fun websiteStats(web: AdGuardWebApi, official: AdGuardApi, query: AdGuardStatsQuery): ApiResult<AdGuardStats> = coroutineScope {
    val companies = async { web.topCompanies(query).orNull()?.companies() }
    // The official last hour counts whole clock hours: its numbers don't belong beside the website's.
    val countries = async { if (query.span == AdGuardStatsSpan.Hour1) null else official.read { countryStats(query, ROWS) }.orNull()?.countries() }
    when (val page = web.stats(query)) {
        is ApiResult.Success -> {
            val stats = page.value
            ApiResult.Success(stats.copy(companies = companies.await() ?: stats.companies, countries = countries.await() ?: stats.countries), page.status)
        }
        is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> {
            // Without the page there is nothing to show them in: don't wait.
            companies.cancel()
            countries.cancel()
            page
        }
    }
}

private suspend fun AdGuardWebApi.topCompanies(query: AdGuardStatsQuery): ApiResult<AdGuardWebCompaniesDto> = adGuardApiCall {
    getCompanies(
        timespan = query.span.apiValue,
        dnsServerIds = query.serverIds.orAll(),
        deviceIds = query.deviceIds.orAll(),
        countries = query.countries.forWebsite().orAll(),
        limit = ROWS,
    ).toAdGuardResult()
}

internal suspend fun AdGuardApi.countryStats(query: AdGuardStatsQuery, limit: Int, cursor: String? = null): Response<AdGuardStatsPageDto> = getCountryStats(
    query.span.apiValue,
    dnsServerIds = query.serverIds.orAll(),
    deviceIds = query.deviceIds.orAll(),
    countries = query.countries.orAll(),
    limit = limit,
    cursor = cursor,
)

/** The website's Statistics page as it is; see [websiteStats]. */
suspend fun AdGuardWebApi.stats(query: AdGuardStatsQuery): ApiResult<AdGuardStats> {
    val result = adGuardApiCall {
        getStatistics(
            timespan = query.span.apiValue,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.forWebsite().orAll(),
        ).toAdGuardResult()
    }
    return when (result) {
        is ApiResult.Success -> {
            val answer = result.value
            answer.time?.combined?.stats.points()?.let { points ->
                ApiResult.Success(
                    AdGuardStats(
                        span = query.span,
                        points = points,
                        contents = answer.contents?.contents(),
                        companies = answer.companies?.companies(),
                        countries = answer.countries?.countries(),
                        domains = answer.domains?.domains(),
                        categories = answer.categories?.blockedBy { it.category },
                        clients = answer.clients?.clients(),
                        blocklists = answer.blocklists?.blockedBy { it.filterId },
                        encrypted = answer.encrypted?.encrypted,
                    ),
                    result.status,
                )
            } ?: missingPoints()
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/**
 * The same cards from the official API, asked at the same time. Only the requests over time are needed; another call that fails
 * costs its own card. `coroutineScope` ends when all seven have, and cancels them together when the user goes on.
 *
 * @param siteOf names a company AdGuard has no name for by its busiest domain; may read a file.
 */
suspend fun AdGuardApi.stats(query: AdGuardStatsQuery, siteOf: (String) -> String): ApiResult<AdGuardStats> = coroutineScope {
    val span = query.span.apiValue
    val servers = query.serverIds.orAll()
    val devices = query.deviceIds.orAll()
    val countries = query.countries.orAll()
    val time = async { read { getTimeStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries) } }
    val contents = async { read { getCategoryStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries) } }
    val companies = async { read { getCompanyDetailedStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries, limit = ROWS) } }
    val destinations = async { read { countryStats(query, ROWS) } }
    val domains = async { read { getDomainStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries, limit = ROWS) } }
    val blocklists = async { read { getFilterListStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries) } }
    val categories = async { read { getBlockedParentalCategoryStats(span, dnsServerIds = servers, deviceIds = devices, countries = countries) } }

    when (val result = time.await()) {
        is ApiResult.Success -> result.value.stats.points()?.let { points ->
            ApiResult.Success(
                AdGuardStats(
                    span = query.span,
                    points = points,
                    contents = contents.await().orNull()?.contents(),
                    companies = companies.await().orNull()?.companyNames(siteOf),
                    countries = destinations.await().orNull()?.countries(),
                    domains = domains.await().orNull()?.domains(),
                    categories = categories.await().orNull()?.blockedBy { it.category }?.biggest(),
                    blocklists = blocklists.await().orNull()?.blockedBy { it.filterId }?.biggest(),
                    wholeHours = query.span == AdGuardStatsSpan.Hour1,
                ),
                result.status,
            )
        } ?: missingPoints()
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

internal suspend fun <T : Any> AdGuardApi.read(call: suspend AdGuardApi.() -> Response<T>): ApiResult<T> =
    adGuardApiCall { call().toAdGuardResult() }

internal fun <T> ApiResult<T>.orNull(): T? = (this as? ApiResult.Success)?.value

/** An answer without the requests over time is broken, not a server without requests. */
internal fun missingPoints() = ApiResult.SerializationFailure(IllegalStateException("statistics without requests over time"))

/** Whether AdGuard keeps statistics for this account; password sign-ins only. `null` when it didn't say. */
suspend fun AdGuardWebApi.areStatisticsKept(): ApiResult<Boolean?> =
    when (val result = adGuardApiCall { getAccountSettings().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.statistics?.retention?.let { it != "NONE" }, result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

// --- one card each ---
// Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9), hence the casts.

/** Also Home's totals; `null` when the answer had no such list. */
internal fun List<AdGuardTimePointDto?>?.points(): List<AdGuardStatsPoint>? = this
    ?.mapNotNull { point -> point?.timeMillis?.let { AdGuardStatsPoint(it, point.value?.queries ?: 0, point.value?.blocked ?: 0) } }
    ?.sortedBy { it.startMillis }

internal fun AdGuardCategoryStatsDto.contents(): List<AdGuardStatsContent>? = (stats as List<AdGuardCategoryStatsRowDto?>?)
    // A type AdGuard adds later has no name here.
    ?.mapNotNull { row -> AdGuardLogContent.fromApi(row?.categoryType)?.let { AdGuardStatsContent(it, row?.queries ?: 0) } }

private fun AdGuardWebCompanyListDto.companies(): List<AdGuardStatsRow>? = stats?.mapNotNull { row ->
    val id = row?.company?.id.clean()
    val name = row?.company?.name.clean()
    if (id == null && name == null) null else AdGuardStatsRow(id, name, row?.value?.queries ?: 0, row?.value?.blocked ?: 0)
}

private fun AdGuardWebCompaniesDto.companies(): List<AdGuardStatsRow>? = companies?.mapNotNull { row ->
    val id = row?.company?.id.clean()
    val name = row?.company?.name.clean()
    if (id == null && name == null) null else AdGuardStatsRow(id, name, row?.stats?.queries ?: 0, row?.stats?.blocked ?: 0)
}

/** The official rows have no ids. A company without a name gets its site, which is the id the website's rows have. */
private fun AdGuardStatsPageDto.companyNames(siteOf: (String) -> String): List<AdGuardStatsRow>? =
    rows { row -> row.companyName.clean()?.let { null to it } ?: row.topQueriesDomain.clean()?.let { siteOf(it) to null } }

internal fun AdGuardStatsPageDto.countries(): List<AdGuardStatsRow>? =
    rows { row -> row.country?.trim()?.let { it.ifEmpty { UNKNOWN_COUNTRY } to null } }

private fun AdGuardStatsPageDto.domains(): List<AdGuardStatsRow>? =
    rows { row -> row.domain.clean()?.let { it to it } }

/** @param names the row's id and name; `null` leaves the row out. */
private fun AdGuardStatsPageDto.rows(names: (AdGuardStatsRowDto) -> Pair<String?, String?>?): List<AdGuardStatsRow>? =
    (stats as List<AdGuardStatsRowDto?>?)?.mapNotNull { row ->
        val (id, name) = row?.let(names) ?: return@mapNotNull null
        AdGuardStatsRow(id, name, row.value?.queries ?: 0, row.value?.blocked ?: 0)
    }

private fun AdGuardWebClientListDto.clients(): List<AdGuardStatsClient>? = stats?.mapNotNull { row ->
    row?.asn?.let { AdGuardStatsClient(it, row.network.clean(), row.country.clean(), row.value?.queries ?: 0, row.value?.blocked ?: 0) }
}

private fun AdGuardBlockedByStatsDto.blockedBy(id: (AdGuardBlockedByRowDto) -> String?): List<AdGuardStatsBlocked>? =
    (stats as List<AdGuardBlockedByRowDto?>?)?.mapNotNull { row -> row?.let(id).clean()?.let { AdGuardStatsBlocked(it, row?.blocked ?: 0) } }

/** These two official calls have no `limit`. */
private fun List<AdGuardStatsBlocked>.biggest(): List<AdGuardStatsBlocked> = sortedByDescending { it.blocked }.take(ROWS)

internal fun String?.clean(): String? = this?.trim()?.takeIf(String::isNotEmpty)
