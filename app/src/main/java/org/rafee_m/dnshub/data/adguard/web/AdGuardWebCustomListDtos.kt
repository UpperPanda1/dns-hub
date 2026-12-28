package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName

// The account's own blocklists (live 2026-12-27, docs/API.md §3.5 "Custom blocklists, measured"). What is sent can hold a password and the
// address of a private list, so none of it prints itself: a `data class` in a log line or a crash report would.

/** `POST /api/v1/filters/custom/preview`, and `source` when adding. AdGuard fetches the list from here; the app never does. */
class AdGuardWebListSourceDto(
    @SerializedName("source_url") val url: String,
    /** HTTP Basic authentication; left out when the list needs none. */
    @SerializedName("username") val user: String? = null,
    @SerializedName("password") val password: String? = null,
) {
    override fun toString(): String = "AdGuardWebListSourceDto(****)"
}

/** `POST /api/v1/filters/custom`. */
class AdGuardWebNewListDto(
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("source") val source: AdGuardWebListSourceDto,
) {
    override fun toString(): String = "AdGuardWebNewListDto(****)"
}

/** `POST /api/v1/filters/custom/{id}`: a field left out stays as it is; an empty description takes it away (live 2026-12-28). */
class AdGuardWebListChangeDto(
    @SerializedName("name") val name: String? = null,
    @SerializedName("description") val description: String? = null,
)

/** The preview: the first 512 characters, and whether AdGuard can read the list. */
class AdGuardWebListPreviewDto(
    @SerializedName("content") val content: String? = null,
    @SerializedName("legible") val legible: Boolean? = null,
    /** `INVALID_CONTENT_TYPE`, `INVALID_CONTENT`, `CONTENT_TOO_LARGE`. */
    @SerializedName("illegitimacy_reason") val reason: String? = null,
)
