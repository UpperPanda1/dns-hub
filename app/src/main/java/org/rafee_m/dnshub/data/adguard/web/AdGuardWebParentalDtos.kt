package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName
import org.rafee_m.dnshub.data.adguard.api.AdGuardEnabledIdDto

/**
 * `GET /api/v1/dns_servers/{id}/settings/parental` (live 2026-12-27), only what the official settings lack: the 25 categories, each
 * `{id, enabled}`. The rest of Parental control is read officially.
 */
data class AdGuardWebParentalDto(
    @SerializedName("blocked_filtering_categories") val blockedCategories: List<AdGuardEnabledIdDto>? = null,
)

/** `GET /api/v1/dns_servers/settings/web_services`: the official catalog plus the group. The icon isn't declared (AG-22). */
data class AdGuardWebServiceGroupDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("group_name") val group: String? = null,
)
