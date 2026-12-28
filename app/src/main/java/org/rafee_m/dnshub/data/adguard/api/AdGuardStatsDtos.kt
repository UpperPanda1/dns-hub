package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.annotations.SerializedName

// Reference lists, statistics and the query log: official API (docs/API.md §3.3–3.4). Nullable fields: see
// AdGuardAccountDtos.kt. Counters are Long (CLAUDE.md §9).

/** `GET /oapi/v2/filter_lists`. Names come in the request's `Accept-Language` [live 2026-11-28]. */
data class AdGuardFilterListPageDto(
    @SerializedName("items") val items: List<AdGuardFilterListDto>? = null,
)

/** One v2 filter list: `type` `INTERNAL` (AdGuard's catalog, details in [internal]) or `CUSTOM` ([custom]). */
data class AdGuardFilterListDto(
    @SerializedName("filter_id") val filterId: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("rules_count") val rulesCount: Long? = null,
    @SerializedName("time_updated") val timeUpdated: String? = null,
    @SerializedName("internal") val internal: AdGuardInternalFilterListDto? = null,
    @SerializedName("custom") val custom: AdGuardCustomFilterListDto? = null,
)

data class AdGuardInternalFilterListDto(
    @SerializedName("homepage_url") val homepageUrl: String? = null,
    @SerializedName("source_url") val sourceUrl: String? = null,
    /** AdGuard's own copy; only its number is used (`…/filter_27.txt`). */
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("tags") val tags: List<String>? = null,
    @SerializedName("categories") val categories: List<AdGuardFilterCategoryDto>? = null,
)

/** A user's own list: where it comes from and whether AdGuard could load it. */
data class AdGuardCustomFilterListDto(
    @SerializedName("source") val source: AdGuardCustomFilterSourceDto? = null,
    @SerializedName("sync_status") val syncStatus: String? = null,
    @SerializedName("availability_status") val availabilityStatus: String? = null,
)

data class AdGuardCustomFilterSourceDto(
    @SerializedName("source_url") val sourceUrl: String? = null,
)

data class AdGuardFilterCategoryDto(
    /** `GENERAL`, `SECURITY`, `REGIONAL`, `OTHER`. */
    @SerializedName("category") val category: String? = null,
)

/** `GET /oapi/v1/web_services`: a service that parental control can block. `icon_svg` is inline SVG text (D13). */
data class AdGuardWebServiceDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("icon_svg") val iconSvg: String? = null,
)

/** `GET /oapi/v1/parental_control_categories`: ids only; the app supplies the labels (D15). */
data class AdGuardCategoryIdDto(
    @SerializedName("id") val id: String? = null,
)

/** `{queries, blocked, companies}` counters of one stats row. */
data class AdGuardQueriesStatsDto(
    @SerializedName("queries") val queries: Long? = null,
    @SerializedName("blocked") val blocked: Long? = null,
    @SerializedName("companies") val companies: Long? = null,
)

/** `GET /oapi/v1/stats/time`: `time_millis` is **milliseconds** [live 2026-11-28]. */
data class AdGuardTimeStatsDto(
    @SerializedName("stats") val stats: List<AdGuardTimePointDto>? = null,
)

data class AdGuardTimePointDto(
    @SerializedName("time_millis") val timeMillis: Long? = null,
    @SerializedName("value") val value: AdGuardQueriesStatsDto? = null,
)

/**
 * One generic page of a stats list (`domains`, `companies`, `companies/detailed`, `countries`, `devices`). Each
 * endpoint fills a different key, so one row type with all keys nullable keeps the interface small.
 */
data class AdGuardStatsPageDto(
    @SerializedName("stats") val stats: List<AdGuardStatsRowDto>? = null,
    @SerializedName("navigation") val navigation: AdGuardNavigationDto? = null,
)

data class AdGuardStatsRowDto(
    @SerializedName("domain") val domain: String? = null,
    @SerializedName("company_name") val companyName: String? = null,
    @SerializedName("domains_count") val domainsCount: Long? = null,
    @SerializedName("top_queries_domain") val topQueriesDomain: String? = null,
    @SerializedName("top_blocked_domain") val topBlockedDomain: String? = null,
    /** ISO 3166 code; `""` = unknown destination. */
    @SerializedName("country") val country: String? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    @SerializedName("last_activity_time_millis") val lastActivityTimeMillis: Long? = null,
    @SerializedName("value") val value: AdGuardQueriesStatsDto? = null,
)

/** `GET /oapi/v1/stats/categories`: queries per category type (`ADS`, `TRACKERS`, `SOCIAL_MEDIA`, `CDN`, `OTHERS`). */
data class AdGuardCategoryStatsDto(
    @SerializedName("stats") val stats: List<AdGuardCategoryStatsRowDto>? = null,
)

data class AdGuardCategoryStatsRowDto(
    @SerializedName("category_type") val categoryType: String? = null,
    @SerializedName("queries") val queries: Long? = null,
)

/** `GET /oapi/v1/stats/filter_lists` and `…/blocked_parental_categories`. */
data class AdGuardBlockedByStatsDto(
    @SerializedName("stats") val stats: List<AdGuardBlockedByRowDto>? = null,
)

data class AdGuardBlockedByRowDto(
    @SerializedName("filter_id") val filterId: String? = null,
    /** Parental category id (spec `BlockedParentalCategoryQueriesStats.category`). */
    @SerializedName("category") val category: String? = null,
    @SerializedName("blocked") val blocked: Long? = null,
)

/** `GET /oapi/v1/query_log`: the next page is the `pages` entry after the one with `current = true`. */
data class AdGuardQueryLogDto(
    @SerializedName("items") val items: List<AdGuardQueryLogItemDto>? = null,
    @SerializedName("pages") val pages: List<AdGuardQueryLogPageDto>? = null,
)

data class AdGuardQueryLogPageDto(
    @SerializedName("page_number") val pageNumber: Int? = null,
    @SerializedName("page_cursor") val pageCursor: String? = null,
    @SerializedName("current") val current: Boolean? = null,
)

/**
 * One query. `dns_proto_type` and `dns_request_type` are plain strings in real answers (`"DOH"`, `"A"`), not what
 * the spec says [live 2026-11-28]. Client network fields are personal data: shown only on request (plan §4.11).
 */
data class AdGuardQueryLogItemDto(
    @SerializedName("time_millis") val timeMillis: Long? = null,
    @SerializedName("domain") val domain: String? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    @SerializedName("dns_server_id") val dnsServerId: String? = null,
    @SerializedName("company_id") val companyId: String? = null,
    @SerializedName("category_type") val categoryType: String? = null,
    @SerializedName("dnssec") val dnssec: Boolean? = null,
    @SerializedName("dns_proto_type") val protocol: String? = null,
    @SerializedName("dns_request_type") val requestType: String? = null,
    @SerializedName("dns_response_type") val responseType: String? = null,
    @SerializedName("asn") val asn: Long? = null,
    @SerializedName("network") val network: String? = null,
    @SerializedName("client_country") val clientCountry: String? = null,
    @SerializedName("response_country") val responseCountry: String? = null,
    @SerializedName("filtering_info") val filtering: AdGuardFilteringInfoDto? = null,
) {
    /** Which site was asked for, by whom, is personal data: never in a log line (CLAUDE.md §11). */
    override fun toString(): String = "AdGuardQueryLogItemDto(****)"
}

data class AdGuardFilteringInfoDto(
    /** `NONE`, `REQUEST_BLOCKED`, `RESPONSE_BLOCKED`, `REQUEST_ALLOWED`, `RESPONSE_ALLOWED`, `MODIFIED`, `UNKNOWN`. */
    @SerializedName("filtering_status") val status: String? = null,
    /** The reason (`FilteringActionSource`): `FILTERS`, `USER_FILTER`, `SAFEBROWSING`, `PARENTAL_*`, … */
    @SerializedName("filtering_type") val source: String? = null,
    @SerializedName("filter_id") val filterId: String? = null,
    @SerializedName("filter_rule") val filterRule: String? = null,
    @SerializedName("blocked_service_id") val blockedServiceId: String? = null,
    @SerializedName("filtering_category_id") val filteringCategoryId: String? = null,
) {
    /** The rule usually holds the site's name. */
    override fun toString(): String = "AdGuardFilteringInfoDto(status=$status, source=$source)"
}
