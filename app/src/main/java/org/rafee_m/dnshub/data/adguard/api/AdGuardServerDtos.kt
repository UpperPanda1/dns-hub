package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.annotations.SerializedName

// Servers ("profiles"), their settings, and devices: official API (docs/API.md §3.4). Nullable fields: see
// AdGuardAccountDtos.kt.

/** `GET /oapi/v2/dns_servers`: one page. */
data class AdGuardDnsServerPageDto(
    @SerializedName("items") val items: List<AdGuardDnsServerDto>? = null,
    @SerializedName("navigation") val navigation: AdGuardNavigationDto? = null,
)

/** A DNS server. `device_ids` is deprecated (removed January 2027) and therefore not declared. */
data class AdGuardDnsServerDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("default") val isDefault: Boolean? = null,
    @SerializedName("devices_count") val devicesCount: Int? = null,
    @SerializedName("settings") val settings: AdGuardDnsServerSettingsDto? = null,
)

/** `POST /oapi/v1/dns_servers`. */
data class AdGuardDnsServerCreateDto(
    @SerializedName("name") val name: String,
)

/** `PUT /oapi/v1/dns_servers/{id}`: rename. */
data class AdGuardDnsServerUpdateDto(
    @SerializedName("name") val name: String,
)

/** `GET /oapi/v1/dns_servers/{id}/settings`. Writes use a JSON object with only the changed field (§3.5). */
data class AdGuardDnsServerSettingsDto(
    @SerializedName("protection_enabled") val protectionEnabled: Boolean? = null,
    @SerializedName("safebrowsing_settings") val safebrowsing: AdGuardSafebrowsingDto? = null,
    @SerializedName("filter_lists_settings") val filterLists: AdGuardFilterListsSettingsDto? = null,
    @SerializedName("user_rules_settings") val userRules: AdGuardUserRulesDto? = null,
    @SerializedName("parental_control_settings") val parental: AdGuardParentalDto? = null,
    @SerializedName("access_settings") val access: AdGuardAccessDto? = null,
    @SerializedName("blocking_mode_settings") val blockingMode: AdGuardBlockingModeDto? = null,
    @SerializedName("block_ttl_seconds") val blockTtlSeconds: Int? = null,
    @SerializedName("block_chrome_prefetch") val blockChromePrefetch: Boolean? = null,
    @SerializedName("block_firefox_canary") val blockFirefoxCanary: Boolean? = null,
    @SerializedName("block_private_relay") val blockPrivateRelay: Boolean? = null,
    @SerializedName("ip_log_enabled") val ipLogEnabled: Boolean? = null,
    @SerializedName("auto_connect_devices_enabled") val autoConnectDevicesEnabled: Boolean? = null,
)

data class AdGuardSafebrowsingDto(
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("block_dangerous_domains") val blockDangerousDomains: Boolean? = null,
    @SerializedName("block_nrd") val blockNewlyRegisteredDomains: Boolean? = null,
    @SerializedName("typosquatting_protection_enabled") val typosquatting: Boolean? = null,
    @SerializedName("homoglyph_protection_enabled") val homoglyph: Boolean? = null,
    @SerializedName("blocking_mode_settings") val blockingMode: AdGuardBlockingModeDto? = null,
)

/** `NONE` (website: "Default"), `NULL_IP`, `REFUSED`, `NXDOMAIN` or `CUSTOM_IP` with the two addresses. */
data class AdGuardBlockingModeDto(
    @SerializedName("blocking_mode") val mode: String? = null,
    @SerializedName("ipv4_blocking_address") val ipv4: String? = null,
    @SerializedName("ipv6_blocking_address") val ipv6: String? = null,
)

data class AdGuardFilterListsSettingsDto(
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("filter_list") val filterList: List<AdGuardEnabledIdDto>? = null,
)

/** `{filter_id, enabled}` in filter settings. */
data class AdGuardEnabledIdDto(
    @SerializedName("filter_id") val filterId: String? = null,
    @SerializedName("id") val id: String? = null,
    @SerializedName("enabled") val enabled: Boolean? = null,
)

data class AdGuardUserRulesDto(
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("rules") val rules: List<String>? = null,
    @SerializedName("rules_count") val rulesCount: Int? = null,
)

/**
 * Parental control as the **official** API returns it. Blocked categories are missing here (write-only in the
 * official API); the private API reads them (docs/API.md §3.9).
 */
data class AdGuardParentalDto(
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("block_adult_websites_enabled") val blockAdultWebsites: Boolean? = null,
    @SerializedName("engines_safe_search_enabled") val safeSearch: Boolean? = null,
    @SerializedName("youtube_safe_search_enabled") val youtubeRestricted: Boolean? = null,
    /** `{id, enabled}` per web service. */
    @SerializedName("blocked_services") val blockedServices: List<AdGuardEnabledIdDto>? = null,
    @SerializedName("screen_time_schedule") val schedule: AdGuardScheduleDto? = null,
)

/** The **pause** schedule: periods when parental control is off (docs/API.md §3.4, corrected 2026-11-28). */
data class AdGuardScheduleDto(
    @SerializedName("daily_schedule") val days: List<AdGuardScheduleDayDto>? = null,
)

/**
 * `periods` is what the app uses. The deprecated `from_time`/`to_time` are not declared (AG-5). The deprecated
 * `enabled` is declared **only to be read**: a day an old client switched off comes back with no periods while its
 * periods stay stored, and the whole schedule is replaced on every write, so such a schedule must not be written
 * (plan 2026-12-19-adguard-parental, P5; AdGuard plan §0.13 K1). The app never sends it.
 */
data class AdGuardScheduleDayDto(
    @SerializedName("day_of_week") val dayOfWeek: String? = null,
    @SerializedName("periods") val periods: List<AdGuardSchedulePeriodDto>? = null,
    @SerializedName("enabled") val legacyEnabled: Boolean? = null,
)

data class AdGuardSchedulePeriodDto(
    @SerializedName("start") val start: AdGuardDayTimeDto? = null,
    @SerializedName("end") val end: AdGuardDayTimeDto? = null,
)

data class AdGuardDayTimeDto(
    @SerializedName("hours") val hours: Int? = null,
    @SerializedName("minutes") val minutes: Int? = null,
)

data class AdGuardAccessDto(
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("allowed_clients") val allowedClients: List<String>? = null,
    @SerializedName("blocked_clients") val blockedClients: List<String>? = null,
    @SerializedName("blocked_domain_rules") val blockedDomainRules: List<String>? = null,
    @SerializedName("block_known_scanners") val blockKnownScanners: Boolean? = null,
)

/** `GET /oapi/v2/devices`: one page. */
data class AdGuardDevicePageDto(
    @SerializedName("items") val items: List<AdGuardDeviceDto>? = null,
    @SerializedName("navigation") val navigation: AdGuardNavigationDto? = null,
)

data class AdGuardDeviceDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    /** `WINDOWS`, `MAC`, `ANDROID`, `IOS`, `LINUX`, `ROUTER`, `SMART_TV`, `GAME_CONSOLE`, `UNKNOWN`. */
    @SerializedName("device_type") val deviceType: String? = null,
    @SerializedName("dns_server_id") val dnsServerId: String? = null,
    @SerializedName("settings") val settings: AdGuardDeviceSettingsDto? = null,
    @SerializedName("dns_addresses") val addresses: AdGuardDnsAddressesDto? = null,
)

data class AdGuardDeviceSettingsDto(
    @SerializedName("protection_enabled") val protectionEnabled: Boolean? = null,
    @SerializedName("detect_doh_auth_only") val detectDohAuthOnly: Boolean? = null,
    @SerializedName("doh_auth_enabled") val dohAuthEnabled: Boolean? = null,
)

/**
 * A device's addresses. `dns_over_tls_url` (`tls://<id>.d.adguard-dns.com`) gives the Android Private DNS
 * hostname. The three `*_with_auth_url` values contain the DoH **password** (AG-21): [toString] hides them so a
 * stray log line or crash report can't leak it. The `adguard:` / `adguardvpn:` deep links into AdGuard's own
 * apps are not declared: the app doesn't use them, and some of them carry the password too.
 */
data class AdGuardDnsAddressesDto(
    @SerializedName("dns_over_tls_url") val dnsOverTlsUrl: String? = null,
    @SerializedName("dns_over_https_url") val dnsOverHttpsUrl: String? = null,
    @SerializedName("dns_over_quic_url") val dnsOverQuicUrl: String? = null,
    @SerializedName("dns_over_https_with_auth_url") val dnsOverHttpsWithAuthUrl: String? = null,
    @SerializedName("ip_addresses") val ipAddresses: List<AdGuardIpAddressDto>? = null,
    @SerializedName("bootstrap_addresses") val bootstrapAddresses: List<String>? = null,
) {
    override fun toString(): String =
        "AdGuardDnsAddressesDto(dnsOverTlsUrl=$dnsOverTlsUrl, dnsOverHttpsUrl=$dnsOverHttpsUrl, " +
            "dnsOverQuicUrl=$dnsOverQuicUrl, dnsOverHttpsWithAuthUrl=" +
            (if (dnsOverHttpsWithAuthUrl == null) "null" else "****") +
            ", ipAddresses=$ipAddresses, bootstrapAddresses=$bootstrapAddresses)"
}

data class AdGuardIpAddressDto(
    @SerializedName("ip_address") val ipAddress: String? = null,
    /** `V4` or `V6`. */
    @SerializedName("type") val type: String? = null,
)

/**
 * `GET /oapi/v1/devices/{id}/dedicated_addresses` (`DedicatedIps`): plain-DNS addresses that belong to this one device,
 * so its requests are recognised without a DoH/DoT identifier. `ipv4_limit` is not declared: the account's own limit
 * (`account/limits.dedicated_ipv4`) is what the plan allows.
 */
data class AdGuardDedicatedAddressesDto(
    @SerializedName("ipv4") val ipv4: List<String?>? = null,
    @SerializedName("ipv6") val ipv6: List<String?>? = null,
)

/** `POST /oapi/v1/devices`. */
data class AdGuardDeviceCreateDto(
    @SerializedName("name") val name: String,
    @SerializedName("device_type") val deviceType: String,
    @SerializedName("dns_server_id") val dnsServerId: String,
)

/** `PUT /oapi/v1/devices/{id}`: only the non-null fields are sent (Gson skips nulls by default). */
data class AdGuardDeviceUpdateDto(
    @SerializedName("name") val name: String? = null,
    @SerializedName("device_type") val deviceType: String? = null,
    @SerializedName("dns_server_id") val dnsServerId: String? = null,
)

/** `PUT /oapi/v1/devices/{id}/settings`. */
data class AdGuardDeviceSettingsUpdateDto(
    @SerializedName("protection_enabled") val protectionEnabled: Boolean? = null,
    @SerializedName("detect_doh_auth_only") val detectDohAuthOnly: Boolean? = null,
)
