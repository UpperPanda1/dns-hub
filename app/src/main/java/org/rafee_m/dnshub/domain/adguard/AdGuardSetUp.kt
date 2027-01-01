package org.rafee_m.dnshub.domain.adguard

// "Set up this device" (plan 2026-12-26-adguard-device-extras, Task 5): which of its addresses a device can use.

/** One way to point a device at its own address. */
enum class AdGuardSetUpWay {
    /** For Android's Private DNS, which speaks only DNS-over-TLS. */
    PrivateDnsHostname,
    DohAddress,
    DotAddress,

    /** A signed file, or a link to it, for iPhone, iPad, Mac and Apple TV, whose settings can't take an address. */
    AppleProfile,

    /** The device's own IP addresses, for what knows no encrypted DNS. */
    PlainAddresses,

    /** AdGuard's shared IPv4 servers, which know the device by its home's address: for what takes neither encrypted DNS nor IPv6. */
    LinkedIp,
}

/**
 * The ways that suit a kind of device, the best first, as AdGuard's own guides have them (https://adguard-dns.io/kb/private-dns/connect-devices/,
 * read 2026-12-26).
 *
 * @param dohPasswordOnly "Deny other protocols" is on. None of these addresses is recognised then, the profile's neither: a device set up
 *   with one would be online without any filtering. So nothing is offered.
 */
fun setUpWays(type: AdGuardLinkDeviceType, dohPasswordOnly: Boolean): List<AdGuardSetUpWay> = if (dohPasswordOnly) {
    emptyList()
} else {
    when (type) {
        AdGuardLinkDeviceType.Android -> listOf(AdGuardSetUpWay.PrivateDnsHostname)
        AdGuardLinkDeviceType.Ios, AdGuardLinkDeviceType.Mac -> listOf(AdGuardSetUpWay.AppleProfile, AdGuardSetUpWay.DohAddress)
        AdGuardLinkDeviceType.Router -> listOf(AdGuardSetUpWay.DotAddress, AdGuardSetUpWay.DohAddress, AdGuardSetUpWay.PlainAddresses, AdGuardSetUpWay.LinkedIp)
        // Last: of all TVs only Apple's knows profiles.
        AdGuardLinkDeviceType.SmartTv -> listOf(AdGuardSetUpWay.PlainAddresses, AdGuardSetUpWay.LinkedIp, AdGuardSetUpWay.AppleProfile)
        AdGuardLinkDeviceType.GameConsole -> listOf(AdGuardSetUpWay.PlainAddresses, AdGuardSetUpWay.LinkedIp)
        AdGuardLinkDeviceType.Windows, AdGuardLinkDeviceType.Linux, AdGuardLinkDeviceType.Other ->
            listOf(AdGuardSetUpWay.DohAddress, AdGuardSetUpWay.DotAddress)
    }
}

/** A file name for the device's profile: letters, digits, spaces and hyphens of its name. */
fun profileFileName(deviceName: String): String = plainFileName(deviceName).ifEmpty { "AdGuard DNS" } + ".mobileconfig"

/** A file name for exported rules, "Default rules.txt": with several servers one can tell the files apart. */
fun rulesFileName(serverName: String): String = "${plainFileName(serverName)} rules".trim() + ".txt"

/** The same for a server's settings, "Default settings.json". */
fun settingsFileName(serverName: String): String = "${plainFileName(serverName)} settings".trim() + ".json"

private fun plainFileName(name: String): String =
    name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().replace(Regex(" +"), " ")
