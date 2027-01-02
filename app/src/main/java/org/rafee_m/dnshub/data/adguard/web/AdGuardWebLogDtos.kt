package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName
import org.rafee_m.dnshub.data.adguard.api.AdGuardCategoryStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardQueryLogPageDto

// The website's query log (`GET /api/v1/query_log/scrollable`, live 2026-12-23, docs/API.md §3.3). `icon_url` is left
// out on purpose: the app never contacts icons.adguard.org (AG-22). Classes holding the visited site or the client
// hide it in `toString()`, because a data class would otherwise print every field into a log line or crash report.

data class AdGuardWebQueryLogDto(
    @SerializedName("items") val items: List<AdGuardWebLogItemDto?>? = null,
    @SerializedName("older_data_cursor") val olderDataCursor: String? = null,
    @SerializedName("has_older_data") val hasOlderData: Boolean? = null,
    /** `null` for a period with a fixed end: nothing new can appear in it. */
    @SerializedName("newer_data_cursor") val newerDataCursor: String? = null,
    /** Only in `…/update`. */
    @SerializedName("has_newer_data") val hasNewerData: Boolean? = null,
)

data class AdGuardWebLogItemDto(
    @SerializedName("unique_id") val uniqueId: String? = null,
    @SerializedName("time_millis") val timeMillis: Long? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    @SerializedName("request") val request: AdGuardWebLogRequestDto? = null,
    @SerializedName("response") val response: AdGuardWebLogResponseDto? = null,
    @SerializedName("device") val device: AdGuardWebLogNameDto? = null,
    @SerializedName("dns_server") val server: AdGuardWebLogNameDto? = null,
)

data class AdGuardWebLogRequestDto(
    @SerializedName("domain") val domain: String? = null,
    @SerializedName("category_type") val categoryType: String? = null,
    @SerializedName("company") val company: AdGuardWebLogCompanyDto? = null,
    @SerializedName("dnssec") val dnssec: Boolean? = null,
    @SerializedName("dns_proto_type") val protocol: String? = null,
    @SerializedName("dns_request_type") val requestType: String? = null,
) {
    override fun toString(): String = "AdGuardWebLogRequestDto(****)"
}

data class AdGuardWebLogCompanyDto(
    @SerializedName("company_id") val id: String? = null,
    /** `null` for about 20 % of the requests: companies AdGuard doesn't know. */
    @SerializedName("company_name") val name: String? = null,
)

data class AdGuardWebLogResponseDto(
    @SerializedName("dns_response_type") val responseType: String? = null,
    @SerializedName("action_status") val status: String? = null,
    @SerializedName("action_source") val source: String? = null,
    @SerializedName("filter_id") val filterId: String? = null,
    @SerializedName("filter_rule") val filterRule: String? = null,
    @SerializedName("blocked_service_id") val blockedServiceId: String? = null,
    @SerializedName("filtering_category_id") val filteringCategoryId: String? = null,
    @SerializedName("ip_info") val ipInfo: AdGuardWebLogIpInfoDto? = null,
) {
    override fun toString(): String = "AdGuardWebLogResponseDto(status=$status, source=$source)"
}

data class AdGuardWebLogIpInfoDto(
    @SerializedName("asn") val asn: Long? = null,
    @SerializedName("client_country") val clientCountry: String? = null,
    /** This and [ipAddress] only while the server's "Log IP addresses" is on. */
    @SerializedName("client_city") val clientCity: String? = null,
    @SerializedName("response_country") val responseCountry: String? = null,
    @SerializedName("network") val network: String? = null,
    @SerializedName("ip_address") val ipAddress: String? = null,
) {
    override fun toString(): String = "AdGuardWebLogIpInfoDto(****)"
}

data class AdGuardWebLogNameDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
) {
    override fun toString(): String = "AdGuardWebLogNameDto(****)"
}

/** `GET /api/v1/stats/companies` (live 2026-12-24). */
data class AdGuardWebCompaniesDto(
    @SerializedName("companies_stats") val companies: List<AdGuardWebCompanyRowDto?>? = null,
    @SerializedName("pages") val pages: List<AdGuardQueryLogPageDto?>? = null,
    /** The company with the most requests, whatever the sort; `null` without data. */
    @SerializedName("top_queries_stats") val topRequested: AdGuardWebCompanyTypesDto? = null,
    @SerializedName("top_blocked_stats") val topBlocked: AdGuardWebCompanyTypesDto? = null,
)

data class AdGuardWebCompanyTypesDto(
    @SerializedName("company") val company: AdGuardWebLogCompanyDto? = null,
    @SerializedName("category_types_stats") val types: AdGuardCategoryStatsDto? = null,
)

data class AdGuardWebCompanyRowDto(
    @SerializedName("company") val company: AdGuardWebLogCompanyDto? = null,
    @SerializedName("domains_count") val domainsCount: Long? = null,
    @SerializedName("top_queries_domain") val topQueriesDomain: String? = null,
    @SerializedName("top_blocked_domain") val topBlockedDomain: String? = null,
    @SerializedName("stats") val stats: AdGuardWebCompanyStatsDto? = null,
) {
    override fun toString(): String = "AdGuardWebCompanyRowDto(****)"
}

data class AdGuardWebCompanyStatsDto(
    @SerializedName("queries") val queries: Long? = null,
    @SerializedName("blocked") val blocked: Long? = null,
)

/** `GET /api/v1/account/settings` (live 2026-12-30), without the website's own theme and the rate limit. */
data class AdGuardWebAccountSettingsDto(
    @SerializedName("protection_enabled") val protectionEnabled: Boolean? = null,
    @SerializedName("query_log_settings") val queryLog: AdGuardWebQueryLogSettingsDto? = null,
    @SerializedName("statistics_settings") val statistics: AdGuardWebStatisticsSettingsDto? = null,
    @SerializedName("timezone") val timezone: AdGuardWebTimezoneDto? = null,
    @SerializedName("statistics_notifications_enabled") val reports: Boolean? = null,
    @SerializedName("rate_limit_settings") val rateLimit: AdGuardWebRateLimitDto? = null,
)

/** Only there when AdGuard has raised the limit, for Team and Enterprise plans (bundle 2027-01-02, not seen in an answer). */
data class AdGuardWebRateLimitDto(
    @SerializedName("requests_per_second") val requestsPerSecond: Long? = null,
)

/** `GET /api/v1/account` (live 2027-01-02), only what the official API lacks. */
data class AdGuardWebAccountDto(
    @SerializedName("license") val license: AdGuardWebLicenseDto? = null,
)

data class AdGuardWebLicenseDto(
    @SerializedName("request_limits") val requests: AdGuardWebRequestLimitsDto? = null,
)

data class AdGuardWebRequestLimitsDto(
    @SerializedName("daily_average_requests_count") val averagePerDay: Long? = null,
)

/** @property retention `NONE`, `HOUR_1`, `HOURS_24`, `DAYS_7`, `DAYS_30` or `DAYS_90`. */
data class AdGuardWebStatisticsSettingsDto(
    @SerializedName("retention") val retention: String? = null,
)

/** @property retention the same six values. `NONE` keeps no log although [enabled] stays `true`. */
data class AdGuardWebQueryLogSettingsDto(
    @SerializedName("query_log_enabled") val enabled: Boolean? = null,
    @SerializedName("retention") val retention: String? = null,
)

/** Also an entry of `GET /api/v1/account/timezones`. */
data class AdGuardWebTimezoneDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("label") val label: String? = null,
)

/**
 * `POST /api/v1/query_log/download_link` (live 2026-12-30). The link is a **secret**: it works without signing in and shows the log as it is at that
 * moment. So it isn't a `data class`, which would print it, and nothing keeps it.
 */
class AdGuardWebLogLinkDto(@SerializedName("download_link") val link: String? = null) {
    override fun toString(): String = "AdGuardWebLogLinkDto(****)"
}
