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
