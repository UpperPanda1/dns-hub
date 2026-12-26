package org.rafee_m.dnshub.data.adguard.logs

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardQueryLogItemDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardQueryLogPageDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebLogItemDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogClient
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.adGuardLogResult

// One page of a server's query log, from either of its two sources (plan 2026-12-23-adguard-logs, Task 3; D23):
// - the website's own call: company names, the client's address, a real id per request; password sign-ins only;
// - the official API: for API-key accounts, and when the website's call fails.
// Both become the same [AdGuardLogEntry], so nothing above this file knows where a page came from.

/** Which of the two logs a page (and its cursor) belongs to: a cursor means nothing to the other one. */
enum class AdGuardLogOrigin { Website, Official }

/**
 * @param entries newest first. May be **empty although there is more** (every request of the page was filtered out here).
 * @param nextCursor for the next, older page; `null` at the end.
 * @param newerCursor to ask for what comes after this page ([newerLogEntries]); `null` from the official log and for a
 *   period with a fixed end.
 */
data class AdGuardLogPage(val entries: List<AdGuardLogEntry>, val nextCursor: String?, val newerCursor: String? = null)

/** @param hasMore more new requests are waiting: AdGuard hands out the **oldest** of them first. */
data class AdGuardLogUpdate(val entries: List<AdGuardLogEntry>, val cursor: String, val hasMore: Boolean)

/** 1–1000; 100 rows take about a second (live 2026-12-23) and fold into about 60. */
private const val LOG_PAGE_SIZE = 100

/** Everything AdGuard may still have. With a shorter period the tab is empty for whoever didn't use the server lately (N1). */
private const val LOG_TIMESPAN = "LAST_DAYS_90"

/**
 * The statuses to ask for. `MODIFIED` belongs to Blocked too, because sites stopped by "Block adult websites" are logged that
 * way (N3); what turns out to be something else is dropped after the answer ([matching]).
 */
private fun AdGuardLogQuery.statuses(): List<String>? = when (status) {
    null -> null
    AdGuardLogResult.Processed -> listOf("NONE", "UNKNOWN")
    AdGuardLogResult.Blocked -> listOf("REQUEST_BLOCKED", "RESPONSE_BLOCKED", "MODIFIED")
    AdGuardLogResult.Unblocked -> listOf("REQUEST_ALLOWED", "RESPONSE_ALLOWED")
    AdGuardLogResult.Modified -> listOf("MODIFIED")
}

private fun List<AdGuardLogEntry>.matching(query: AdGuardLogQuery): List<AdGuardLogEntry> =
    if (query.status == null) this else filter { it.result == query.status }

/** Retrofit leaves a `null` parameter out; an empty list would do the same, but says less clearly that it means "all". */
private fun List<String>.orAll(): List<String>? = takeIf { it.isNotEmpty() }

/** A page of the log as the website reads it. */
suspend fun AdGuardWebApi.logPage(query: AdGuardLogQuery, cursor: String? = null): ApiResult<AdGuardLogPage> {
    val result = adGuardApiCall {
        getQueryLog(
            timeFromMillis = query.fromMillis,
            timeToMillis = query.toMillis,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.orAll(),
            companies = query.companyIds.orAll(),
            statuses = query.statuses(),
            categories = query.contents.orAll(),
            parentalCategories = query.categories.orAll(),
            search = query.search,
            cursor = cursor,
            limit = LOG_PAGE_SIZE,
        ).toAdGuardResult()
    }
    return when (result) {
        is ApiResult.Success -> {
            val items = result.value.items ?: return missingItems()
            ApiResult.Success(
                AdGuardLogPage(
                    entries = items.mapNotNull { it?.toEntry() }.matching(query),
                    nextCursor = result.value.olderDataCursor
                        ?.takeIf { result.value.hasOlderData == true && it.isNotBlank() && it != cursor },
                    newerCursor = result.value.newerDataCursor?.takeIf(String::isNotBlank),
                ),
                result.status,
            )
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/**
 * The requests made since [cursor] (a page's `newerCursor`, or the last update's own), newest first. The period isn't sent, as
 * on the website: what is new is in it, unless it has a fixed end, and then there is no cursor.
 *
 * AdGuard answers this only for a recent cursor: complete after 90 minutes, **empty without an error** after two days (live
 * 2026-12-23). So after a longer pause the caller reads the newest page instead.
 */
suspend fun AdGuardWebApi.newerLogEntries(query: AdGuardLogQuery, cursor: String): ApiResult<AdGuardLogUpdate> {
    val result = adGuardApiCall {
        getNewerQueryLog(
            cursor = cursor,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.orAll(),
            companies = query.companyIds.orAll(),
            statuses = query.statuses(),
            categories = query.contents.orAll(),
            parentalCategories = query.categories.orAll(),
            search = query.search,
            limit = LOG_PAGE_SIZE,
        ).toAdGuardResult()
    }
    return when (result) {
        is ApiResult.Success -> {
            val items = result.value.items ?: return missingItems()
            val next = result.value.newerDataCursor?.takeIf(String::isNotBlank)
            ApiResult.Success(
                AdGuardLogUpdate(
                    entries = items.mapNotNull { it?.toEntry() }.matching(query),
                    cursor = next ?: cursor,
                    hasMore = result.value.hasNewerData == true && next != null && next != cursor,
                ),
                result.status,
            )
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/**
 * The same page from the official API. The period and the filters go **with** the cursor: a cursor alone is refused
 * (400, live 2026-12-23), and so is a period with only one end. `pages` is a sliding window around the current page, so
 * the next one is the entry after it, never the last.
 *
 * A query that needs the website's log is **not sent** (F7): this API ignores a parental category without a word and would
 * answer with every request.
 */
suspend fun AdGuardApi.logPage(query: AdGuardLogQuery, cursor: String? = null): ApiResult<AdGuardLogPage> {
    if (query.needsWebsite) {
        return ApiResult.SerializationFailure(IllegalArgumentException("This filter needs the website's query log"))
    }
    val anyTime = query.fromMillis == null && query.toMillis == null
    val result = adGuardApiCall {
        getQueryLog(
            timespan = if (anyTime) LOG_TIMESPAN else null,
            timeFromMillis = if (anyTime) null else query.fromMillis ?: 0L,
            timeToMillis = if (anyTime) null else query.toMillis ?: query.nowMillis,
            dnsServerIds = query.serverIds.orAll(),
            deviceIds = query.deviceIds.orAll(),
            countries = query.countries.orAll(),
            statuses = query.statuses(),
            categories = query.contents.orAll(),
            search = query.search,
            limit = LOG_PAGE_SIZE,
            cursor = cursor,
        ).toAdGuardResult()
    }
    return when (result) {
        is ApiResult.Success -> {
            // Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9).
            val items: List<AdGuardQueryLogItemDto?> = result.value.items ?: return missingItems()
            ApiResult.Success(
                AdGuardLogPage(
                    entries = items.mapNotNull { it?.toEntry() }.matching(query),
                    nextCursor = result.value.pages.orEmpty().nextCursor(),
                ),
                result.status,
            )
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

/** An answer without a list is broken, not an empty log. */
/**
 * How the device was connected last ("DOT"), from its newest request in 90 days; `null` when there is none. The website reads it with
 * its own call, this one works with an API key too.
 */
suspend fun AdGuardApi.lastProtocol(deviceId: String): ApiResult<String?> {
    val result = adGuardApiCall { getQueryLog(timespan = LOG_TIMESPAN, deviceIds = listOf(deviceId), limit = 1).toAdGuardResult() }
    return when (result) {
        is ApiResult.Success -> {
            val items: List<AdGuardQueryLogItemDto?> = result.value.items ?: return missingItems()
            ApiResult.Success(items.firstOrNull()?.protocol.clean(), result.status)
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }
}

private fun missingItems() = ApiResult.SerializationFailure(IllegalStateException("query log without items"))

/** `pages` is a sliding window: the next page is the entry after the current one. Also the website's companies. */
internal fun List<AdGuardQueryLogPageDto?>.nextCursor(): String? {
    val current = indexOfFirst { it?.current == true }
    if (current < 0) return null
    return getOrNull(current + 1)?.pageCursor?.takeIf(String::isNotBlank)
}

/** `null` without a name or a time: such a row could neither be shown nor sorted. */
private fun AdGuardWebLogItemDto.toEntry(): AdGuardLogEntry? {
    val source = AdGuardLogSource.fromApi(response?.source)
    val ip = response?.ipInfo
    return AdGuardLogEntry(
        id = uniqueId.clean(),
        timeMillis = timeMillis ?: return null,
        domain = request?.domain.clean() ?: return null,
        result = adGuardLogResult(response?.status, source),
        source = source,
        deviceId = deviceId.clean() ?: device?.id.clean(),
        deviceName = device?.name.clean(),
        serverId = server?.id.clean(),
        serverName = server?.name.clean(),
        blocklistId = response?.filterId.clean(),
        rule = response?.filterRule.clean(),
        serviceId = response?.blockedServiceId.clean(),
        categoryId = response?.filteringCategoryId.clean(),
        requestType = request?.requestType.clean(),
        responseCode = response?.responseType.clean(),
        protocol = request?.protocol.clean(),
        content = AdGuardLogContent.fromApi(request?.categoryType),
        company = request?.company?.name.clean(),
        dnssec = request?.dnssec,
        destinationCountry = ip?.responseCountry.clean(),
        client = AdGuardLogClient(
            country = ip?.clientCountry.clean(),
            city = ip?.clientCity.clean(),
            network = ip?.network.clean(),
            asn = ip?.asn,
            ipAddress = ip?.ipAddress.clean(),
        ),
    )
}

private fun AdGuardQueryLogItemDto.toEntry(): AdGuardLogEntry? {
    val source = AdGuardLogSource.fromApi(filtering?.source)
    val domain = domain.clean() ?: return null
    return AdGuardLogEntry(
        timeMillis = timeMillis ?: return null,
        domain = domain,
        result = adGuardLogResult(filtering?.status, source),
        source = source,
        deviceId = deviceId.clean(),
        serverId = dnsServerId.clean(),
        blocklistId = filtering?.filterId.clean(),
        rule = filtering?.filterRule.clean(),
        serviceId = filtering?.blockedServiceId.clean(),
        categoryId = filtering?.filteringCategoryId.clean(),
        requestType = requestType.clean(),
        responseCode = responseType.clean(),
        protocol = protocol.clean(),
        content = AdGuardLogContent.fromApi(categoryType),
        // For a company AdGuard doesn't know, the id is just the site's domain: that says nothing new.
        company = companyId.clean()?.takeUnless { domain == it || domain.endsWith(".$it") },
        dnssec = dnssec,
        destinationCountry = responseCountry.clean(),
        client = AdGuardLogClient(country = clientCountry.clean(), network = network.clean(), asn = asn),
    )
}

private fun String?.clean(): String? = this?.trim()?.takeIf(String::isNotEmpty)
