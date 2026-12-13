package org.rafee_m.dnshub.data.adguard.device

import org.rafee_m.dnshub.data.provider.PrivateDnsHostname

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
)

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
