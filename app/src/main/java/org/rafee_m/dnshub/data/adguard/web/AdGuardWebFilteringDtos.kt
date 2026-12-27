package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName

/** `GET /api/v1/devices/{id}/filtering_info` (live 2026-12-27). The values are those of the query log. */
data class AdGuardWebFilteringInfoDto(
    /** `NONE`, `REQUEST_BLOCKED`, `REQUEST_ALLOWED`, `MODIFIED`, … (`FilteringActionStatus`). */
    @SerializedName("action_status") val status: String? = null,
    /** `USER_FILTER`, `FILTERS`, … (`FilteringActionSource`). */
    @SerializedName("action_source") val source: String? = null,
    @SerializedName("filter_id") val filterId: String? = null,
    @SerializedName("rule_text") val rule: String? = null,
    @SerializedName("blocked_service_id") val serviceId: String? = null,
    @SerializedName("filtering_category_id") val categoryId: String? = null,
) {
    /** The rule names the site that was looked up. */
    override fun toString(): String = "AdGuardWebFilteringInfoDto(status=$status, source=$source)"
}
