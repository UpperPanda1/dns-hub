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
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.adGuardLogResult

// One page of a server's query log, from either of its two sources (plan 2026-12-23-adguard-logs, Task 3; D23):
// - the website's own call: company names, the client's address, a real id per request; password sign-ins only;
// - the official API: for API-key accounts, and when the website's call fails.
// Both become the same [AdGuardLogEntry], so nothing above this file knows where a page came from.

/** Which of the two logs a page (and its cursor) belongs to: a cursor means nothing to the other one. */
enum class AdGuardLogOrigin { Website, Official }

/** What the list shows: every request, or only the blocked ones. */
enum class AdGuardLogFilter { All, Blocked }

/**
 * @param entries newest first. May be **empty although there is more** (every request of the page was filtered out here).
 * @param nextCursor for the next, older page; `null` at the end.
 */
data class AdGuardLogPage(val entries: List<AdGuardLogEntry>, val nextCursor: String?)

/** 1–1000; 100 rows take about a second (live 2026-12-23) and fold into about 60. */
private const val LOG_PAGE_SIZE = 100

/** Everything AdGuard may still have. With a shorter period the tab is empty for whoever didn't use the server lately (N1). */
private const val LOG_TIMESPAN = "LAST_DAYS_90"

/**
 * `MODIFIED` is asked for too, because sites stopped by "Block adult websites" are logged that way (N3); what turns out
 * not to be blocked is dropped after the answer.
 */
private val BLOCKED_STATUSES = listOf("REQUEST_BLOCKED", "RESPONSE_BLOCKED", "MODIFIED")

private fun AdGuardLogFilter.statuses(): List<String>? = when (this) {
    AdGuardLogFilter.All -> null
    AdGuardLogFilter.Blocked -> BLOCKED_STATUSES
}

private fun List<AdGuardLogEntry>.matching(filter: AdGuardLogFilter): List<AdGuardLogEntry> = when (filter) {
    AdGuardLogFilter.All -> this
    AdGuardLogFilter.Blocked -> filter { it.result == AdGuardLogResult.Blocked }
}

/** A page of server [serverId]'s log as the website reads it. */
suspend fun AdGuardWebApi.logPage(
    serverId: String,
    filter: AdGuardLogFilter,
    cursor: String? = null,
): ApiResult<AdGuardLogPage> {
    val result = adGuardApiCall {
        getQueryLog(dnsServerIds = listOf(serverId), statuses = filter.statuses(), cursor = cursor, limit = LOG_PAGE_SIZE).toAdGuardResult()
    }
    return when (result) {
        is ApiResult.Success -> {
            val items = result.value.items ?: return missingItems()
            ApiResult.Success(
                AdGuardLogPage(
                    entries = items.mapNotNull { it?.toEntry() }.matching(filter),
                    nextCursor = result.value.olderDataCursor
                        ?.takeIf { result.value.hasOlderData == true && it.isNotBlank() && it != cursor },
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
 * (400, live 2026-12-23). `pages` is a sliding window around the current page, so the next one is the entry after it,
 * never the last.
 */
suspend fun AdGuardApi.logPage(
    serverId: String,
    filter: AdGuardLogFilter,
    cursor: String? = null,
): ApiResult<AdGuardLogPage> {
    val result = adGuardApiCall {
        getQueryLog(
            timespan = LOG_TIMESPAN,
            dnsServerIds = listOf(serverId),
            statuses = filter.statuses(),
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
                    entries = items.mapNotNull { it?.toEntry() }.matching(filter),
                    nextCursor = result.value.pages.orEmpty().next(),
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
private fun missingItems() = ApiResult.SerializationFailure(IllegalStateException("query log without items"))

private fun List<AdGuardQueryLogPageDto?>.next(): String? {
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
