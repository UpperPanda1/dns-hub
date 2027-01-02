package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName
import org.rafee_m.dnshub.data.adguard.api.AdGuardDeviceSettingsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardIpAddressDto

/**
 * `GET /api/v1/devices/{id}` (live 2027-01-01), only what the page "Linked IPv4 address" needs. The same answer holds the device's DNS-over-HTTPS
 * password: what isn't declared is never read.
 *
 * The two links are secrets: whoever has one can link an address to this device, without signing in. So [toString] hides them.
 */
data class AdGuardWebDeviceDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("linked_ip") val linkedIp: String? = null,
    /** `/linkip/<device>/<token>`, a path on another host ([AdGuardLinkIpApi]). */
    @SerializedName("linked_ip_bind_url") val linkPath: String? = null,
    /** `/ddns/<device>/<token>/`; the name goes behind it. */
    @SerializedName("ddns_domain_bind_url") val ddnsPath: String? = null,
    @SerializedName("ddns_domain_id") val ddnsId: Long? = null,
    @SerializedName("settings") val settings: AdGuardDeviceSettingsDto? = null,
    @SerializedName("dns_addresses") val addresses: AdGuardWebDeviceAddressesDto? = null,
) {
    override fun toString(): String = "AdGuardWebDeviceDto(id=$id, linkedIp=$linkedIp, ddnsId=$ddnsId)"
}

/** Only AdGuard's shared DNS servers, which recognize a device by its linked address. */
data class AdGuardWebDeviceAddressesDto(
    @SerializedName("ip_addresses") val ipAddresses: List<AdGuardIpAddressDto?>? = null,
)

/** One entry of `GET /api/v1/devices/ddns`: the names of all devices of the account. */
data class AdGuardWebDdnsDto(
    @SerializedName("ddns_domain_id") val id: Long? = null,
    @SerializedName("ddns_domain_name") val name: String? = null,
    /** `2027-01-01T05:24:38Z`. */
    @SerializedName("last_update_time") val updated: String? = null,
    /** `SUCCESS` or `FAILED`. */
    @SerializedName("update_status") val status: String? = null,
)

/**
 * What goes into the profile. The first two are required (400 without them).
 *
 * @param filteringType `DEFAULT`; the others are for AdGuard's public servers.
 * @param bootstrapIps with the servers' IP addresses, as the official file always has them: the device then finds the server without asking another one.
 */
data class AdGuardWebProfileRequestDto(
    @SerializedName("dns_proto_type") val protocol: String,
    @SerializedName("filtering_type") val filteringType: String = "DEFAULT",
    @SerializedName("bootstrap_ips") val bootstrapIps: Boolean = true,
    @SerializedName("exclude_wifi_networks") val wifi: List<String>,
    @SerializedName("exclude_domain") val domains: List<String>,
) {
    /** A Wi-Fi name is personal. */
    override fun toString(): String = "AdGuardWebProfileRequestDto($protocol, ${wifi.size} wifi, ${domains.size} domains)"
}

/** Whoever has the link can set up a device with it, so it isn't a `data class`, which would print it. */
class AdGuardWebProfileLinkDto(@SerializedName("download_link") val link: String? = null) {
    override fun toString(): String = "AdGuardWebProfileLinkDto(****)"
}

/** `GET /api/v1/dns_servers/{id}/devices_detailed` (live 2027-01-02). */
data class AdGuardWebDevicesDto(
    @SerializedName("devices") val devices: List<AdGuardWebDeviceInDetailDto?>? = null,
)

data class AdGuardWebDeviceInDetailDto(
    @SerializedName("device") val device: AdGuardWebDeviceIdDto? = null,
    @SerializedName("activity") val activity: AdGuardWebDeviceActivityDto? = null,
)

/** The answer has the device's password and its links here, which need no sign-in: what isn't declared is never read. */
data class AdGuardWebDeviceIdDto(
    @SerializedName("id") val id: String? = null,
)

/** @property protocol is there also when [lastTime] isn't, for a device that never sent a request. */
data class AdGuardWebDeviceActivityDto(
    @SerializedName("last_activity_time") val lastTime: String? = null,
    @SerializedName("dns_proto_type") val protocol: String? = null,
)
