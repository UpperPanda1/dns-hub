package org.rafee_m.dnshub.data.adguard.device

import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkDeviceType
import org.rafee_m.dnshub.domain.adguard.isLinkHost

/**
 * AdGuard's device types, in the order "Add device" offers them (this phone's type first). [apiValue] is the
 * `device_type` constant (docs/API.md §3.4); AdGuard's own dashboard calls `UNKNOWN` "Other"
 * (docs/adguard-dashboard-inventory.md, constants table).
 */
enum class AdGuardDeviceType(val apiValue: String) {
    Android("ANDROID"),
    Ios("IOS"),
    Windows("WINDOWS"),
    Mac("MAC"),
    Linux("LINUX"),
    Router("ROUTER"),
    SmartTv("SMART_TV"),
    GameConsole("GAME_CONSOLE"),
    Other("UNKNOWN"),
    ;

    companion object {
        /** A type AdGuard adds later, or none at all, reads as [Other]: the list still shows the device. */
        fun fromApi(value: String?): AdGuardDeviceType =
            entries.firstOrNull { it.apiValue.equals(value?.trim(), ignoreCase = true) } ?: Other
    }
}

/** The same type as the link for automatic connection writes it. */
val AdGuardDeviceType.linkType: AdGuardLinkDeviceType
    get() = when (this) {
        AdGuardDeviceType.Android -> AdGuardLinkDeviceType.Android
        AdGuardDeviceType.Ios -> AdGuardLinkDeviceType.Ios
        AdGuardDeviceType.Windows -> AdGuardLinkDeviceType.Windows
        AdGuardDeviceType.Mac -> AdGuardLinkDeviceType.Mac
        AdGuardDeviceType.Linux -> AdGuardLinkDeviceType.Linux
        AdGuardDeviceType.Router -> AdGuardLinkDeviceType.Router
        AdGuardDeviceType.SmartTv -> AdGuardLinkDeviceType.SmartTv
        AdGuardDeviceType.GameConsole -> AdGuardLinkDeviceType.GameConsole
        AdGuardDeviceType.Other -> AdGuardLinkDeviceType.Other
    }

/**
 * One device of an AdGuard DNS server, as the Devices list shows it (plan 2026-12-13, Task 3).
 *
 * Only what the list needs is kept. The `*_with_auth_url` addresses carry the device's DoH **password**
 * (screens design §4.5, AG-21), so they are never read into this model; the device page (Task 4) reads its addresses
 * itself.
 *
 * @param privateDnsHost the Android Private DNS hostname, from `dns_over_tls_url` (Task 2's rule); `null` when
 *   AdGuard sent none that Private DNS can use.
 * @param protectionEnabled `null` when AdGuard didn't say: the list then shows nothing about protection.
 */
data class AdGuardDevice(
    val id: String,
    val name: String,
    val type: AdGuardDeviceType,
    val serverId: String?,
    val protectionEnabled: Boolean?,
    val privateDnsHost: PrivateDnsHostname?,
) {
    /** It added itself with a link: AdGuard doesn't let its type or server be changed, and deletes it with its server. */
    val addedByLink: Boolean get() = isLinkHost(privateDnsHost?.ascii, serverId)
}

/** Why "Add device" refused a name before asking AdGuard (`DeviceCreate.name`, 1–64 characters, docs/API.md §3.3). */
enum class AdGuardDeviceNameError { Required, TooLong }

const val ADGUARD_DEVICE_NAME_MAX_LENGTH = 64

/**
 * Checks a device name the way AdGuard's API documents it: 1–64 characters, after leading and trailing spaces are
 * trimmed (the name sent is the trimmed one). Counted in UTF-16 units, which is never more lenient than counting
 * characters, so a name refused by AdGuard for its length is refused here first; AdGuard's own answer (400) still
 * covers anything else it refuses.
 */
fun adGuardDeviceNameError(name: String): AdGuardDeviceNameError? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> AdGuardDeviceNameError.Required
        trimmed.length > ADGUARD_DEVICE_NAME_MAX_LENGTH -> AdGuardDeviceNameError.TooLong
        else -> null
    }
}

/**
 * A device's encrypted addresses, as the website's "Encrypted DNS server addresses" lists them (plan Task 4a). Each is
 * `null` when AdGuard sent none, or one that isn't a plain address of the expected kind (see `deviceDetail`): a value
 * with a login inside (the DoH-with-password form, AG-21) is never kept.
 *
 * @param dnsOverTls `tls://<id>.d.adguard-dns.com`; its host is what Android's Private DNS uses
 *   ([AdGuardDevice.privateDnsHost]).
 */
data class AdGuardDeviceAddresses(
    val dnsOverTls: String?,
    val dnsOverHttps: String?,
    val dnsOverQuic: String?,
)

/** What a device's own page shows from `GET /oapi/v1/devices/{id}`. */
data class AdGuardDeviceDetail(
    val device: AdGuardDevice,
    val addresses: AdGuardDeviceAddresses,
)

/**
 * The plain-DNS addresses that belong to this one device ("Dedicated IPv4/IPv6 addresses" on the website). The
 * device's `ip_addresses` are **not** these: they are AdGuard's shared resolvers, which recognise a device only after
 * IP linking (a private-API feature), so the device page doesn't list them as the device's own.
 */
data class AdGuardDedicatedAddresses(
    val ipv4: List<String>,
    val ipv6: List<String>,
)

/**
 * One change to a device through `PUT /oapi/v1/devices/{id}`, which changes only the fields sent ("Only the specified
 * fields will be modified", OpenAPI v1.17.4). A sealed interface, so each edit on the device page is exactly one of
 * these and the body builder lists them all without an `else` (CLAUDE.md §9 "Outcomes are types").
 */
sealed interface AdGuardDeviceChange {
    /** Trimmed before sending; checked with [adGuardDeviceNameError] first. */
    data class Name(val name: String) : AdGuardDeviceChange
    data class Type(val type: AdGuardDeviceType) : AdGuardDeviceChange

    /** Moves the device to another server of the same account. */
    data class Server(val serverId: String) : AdGuardDeviceChange
}
