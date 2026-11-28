package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.annotations.SerializedName

// Account-level answers of the official AdGuard DNS API (docs/API.md §3.3–3.4).
//
// Why every field is nullable with a default: Gson fills objects without calling Kotlin constructors, so a
// non-null Kotlin type can still hold null at runtime and crash later. With all defaults present Kotlin also
// generates the no-argument constructor Gson prefers (CLAUDE.md §9 "JSON models"). Values are checked in the
// mappers, not here. Enums stay `String` so a value AdGuard adds later can't break parsing.

/** `GET /oapi/v1/user`. */
data class AdGuardUserDto(
    @SerializedName("email") val email: String? = null,
)

/** One entry of `GET /oapi/v1/accounts`: an account this login can reach (own, or as a team member). */
data class AdGuardAccessibleAccountDto(
    @SerializedName("account_id") val accountId: Long? = null,
    @SerializedName("owner_email") val ownerEmail: String? = null,
    /** `OWNER`, `ADMIN` or `VIEWER` (VIEWER = read-only). */
    @SerializedName("access_level") val accessLevel: String? = null,
    /** `HOME` or `BUSINESS`. */
    @SerializedName("account_type") val accountType: String? = null,
    @SerializedName("organization_name") val organizationName: String? = null,
)

/** A `{used, limit}` pair of `GET /oapi/v1/account/limits`. Counters are `Long` (CLAUDE.md §9). */
data class AdGuardLimitDto(
    @SerializedName("used") val used: Long? = null,
    @SerializedName("limit") val limit: Long? = null,
)

/** `GET /oapi/v1/account/limits`. */
data class AdGuardAccountLimitsDto(
    @SerializedName("requests") val requests: AdGuardLimitDto? = null,
    @SerializedName("devices") val devices: AdGuardLimitDto? = null,
    @SerializedName("dns_servers") val dnsServers: AdGuardLimitDto? = null,
    @SerializedName("dedicated_ipv4") val dedicatedIpv4: AdGuardLimitDto? = null,
    @SerializedName("access_rules") val accessRules: AdGuardLimitDto? = null,
    @SerializedName("user_rules") val userRules: AdGuardLimitDto? = null,
)

/** `GET /oapi/v1/account/license` (account owners only). */
data class AdGuardLicenseDto(
    /** `STARTER`, `PERSONAL`, `TEAM` or `ENTERPRISE`. */
    @SerializedName("license_type") val licenseType: String? = null,
    /** `VALID`, `EXPIRED` or `BLOCKED`. */
    @SerializedName("status") val status: String? = null,
    @SerializedName("expiration_date") val expirationDate: String? = null,
)

/** Cursor pagination of v2 lists and stats lists: the next page is `next.pageCursor`; none = last page. */
data class AdGuardNavigationDto(
    @SerializedName("next") val next: AdGuardPageRefDto? = null,
    @SerializedName("prev") val prev: AdGuardPageRefDto? = null,
)

data class AdGuardPageRefDto(
    @SerializedName("page_cursor") val pageCursor: String? = null,
    @SerializedName("page_number") val pageNumber: Int? = null,
)
