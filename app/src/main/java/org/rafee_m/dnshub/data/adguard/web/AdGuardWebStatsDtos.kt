package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName
import org.rafee_m.dnshub.data.adguard.api.AdGuardBlockedByStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardCategoryStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardQueriesStatsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsPageDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardTimePointDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardTimeStatsDto

// The website's whole Statistics page in one answer (`GET /api/v1/stats/general`, live 2026-12-23, docs/API.md §3.3). Most of
// its parts have the shape of an official answer, so those classes are used again. Its `icon_url`s are left out (AG-22).

data class AdGuardWebStatsDto(
    @SerializedName("time_stats") val time: AdGuardWebTimeStatsDto? = null,
    @SerializedName("category_types_stats") val contents: AdGuardCategoryStatsDto? = null,
    @SerializedName("companies_stats") val companies: AdGuardWebCompanyListDto? = null,
    @SerializedName("countries_stats") val countries: AdGuardStatsPageDto? = null,
    @SerializedName("domains_stats") val domains: AdGuardStatsPageDto? = null,
    @SerializedName("queries_encrypted_stats") val encrypted: AdGuardWebEncryptedStatsDto? = null,
    @SerializedName("clients_stats") val clients: AdGuardWebClientListDto? = null,
    @SerializedName("blocked_parental_categories_stats") val categories: AdGuardBlockedByStatsDto? = null,
    @SerializedName("blocked_filter_lists_stats") val blocklists: AdGuardBlockedByStatsDto? = null,
)

/** The answer also has one series per number and a `prev_overall_stats` that is always `null` here. */
data class AdGuardWebTimeStatsDto(
    @SerializedName("combined_stats") val combined: AdGuardTimeStatsDto? = null,
)

data class AdGuardWebCompanyListDto(
    @SerializedName("stats") val stats: List<AdGuardWebCompanyValueDto?>? = null,
)

data class AdGuardWebCompanyValueDto(
    @SerializedName("company") val company: AdGuardWebLogCompanyDto? = null,
    @SerializedName("value") val value: AdGuardQueriesStatsDto? = null,
)

data class AdGuardWebEncryptedStatsDto(
    @SerializedName("queries_encrypted") val encrypted: Long? = null,
)

data class AdGuardWebClientListDto(
    @SerializedName("stats") val stats: List<AdGuardWebClientRowDto?>? = null,
)

/** The network the requests came from. */
data class AdGuardWebClientRowDto(
    @SerializedName("asn") val asn: Long? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("network") val network: String? = null,
    @SerializedName("value") val value: AdGuardQueriesStatsDto? = null,
) {
    override fun toString(): String = "AdGuardWebClientRowDto(****)"
}

// The website's Home (`GET /api/v1/stats/dashboard`, live 2026-12-24, docs/API.md §3.3 "Home, measured").

data class AdGuardWebDashboardDto(
    @SerializedName("time_stats") val time: AdGuardWebDashboardTimeDto? = null,
)

data class AdGuardWebDashboardTimeDto(
    @SerializedName("combined_stats") val combined: AdGuardWebDashboardCombinedDto? = null,
    /** The totals of the period before; zeros when there was nothing. */
    @SerializedName("prev_overall_stats") val before: AdGuardQueriesStatsDto? = null,
)

data class AdGuardWebDashboardCombinedDto(
    @SerializedName("stats") val stats: List<AdGuardTimePointDto?>? = null,
    @SerializedName("overall") val overall: AdGuardQueriesStatsDto? = null,
)
