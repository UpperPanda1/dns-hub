package org.rafee_m.dnshub.domain.adguard

// Linking an IP address (plan 2026-12-31-adguard-linked-ip): what AdGuard's status means, and what the user is asked before.

/** Who the address of this connection belongs to at AdGuard. One address belongs to one device. */
sealed interface AdGuardAddressUse {
    data object Free : AdGuardAddressUse
    data object ThisDevice : AdGuardAddressUse

    /** Another device of the same account loses it, without a word from AdGuard [live 2026-12-31]. [name] is `null` when AdGuard didn't say. */
    data class OtherDevice(val name: String?) : AdGuardAddressUse
    data object OtherAccount : AdGuardAddressUse

    /** AdGuard takes it for a company's, a VPN's or a data centre's. */
    data object NotHome : AdGuardAddressUse

    /** A status this version doesn't know. */
    data object Unknown : AdGuardAddressUse
}

fun addressUse(status: String?, deviceName: String?): AdGuardAddressUse = when (status) {
    "FREE" -> AdGuardAddressUse.Free
    "BUSY_SAME_DEVICE" -> AdGuardAddressUse.ThisDevice
    "BUSY_SAME_USER" -> AdGuardAddressUse.OtherDevice(deviceName?.trim()?.takeIf(String::isNotEmpty))
    "BUSY_ANOTHER_USER" -> AdGuardAddressUse.OtherAccount
    "NON_RESIDENT_ADDRESS" -> AdGuardAddressUse.NotHome
    else -> AdGuardAddressUse.Unknown
}

/** The address AdGuard sees this phone come from now, and whose it is. */
data class AdGuardConnection(val address: String, val use: AdGuardAddressUse) {
    val canBeLinked: Boolean
        get() = when (use) {
            AdGuardAddressUse.Free, is AdGuardAddressUse.OtherDevice -> true
            AdGuardAddressUse.ThisDevice, AdGuardAddressUse.OtherAccount, AdGuardAddressUse.NotHome, AdGuardAddressUse.Unknown -> false
        }
}

/** How this phone is connected, as far as it says whether its address is that of a home. */
enum class PhoneNetwork {
    /** Wi-Fi or a cable. It may be a café's: the page says "do this at home", for the phone can't tell. */
    Home,
    Vpn,

    /** Mobile data, or nothing the phone could name. */
    Other,
}

/** With a VPN the address is the VPN's, whatever carries it. */
fun phoneNetwork(wifiOrCable: Boolean, vpn: Boolean): PhoneNetwork = when {
    vpn -> PhoneNetwork.Vpn
    wifiOrCable -> PhoneNetwork.Home
    else -> PhoneNetwork.Other
}

/**
 * Why linking now may not do what the user wants.
 *
 * @param takenFrom the device that loses the address.
 * @param notRecognized the device accepts only DNS-over-HTTPS with a password, or nobody knows: AdGuard links it all the same and says so
 *   [live 2027-01-01], but a TV that uses the address may then be online without any filtering.
 */
data class AdGuardLinkDoubts(val network: PhoneNetwork, val takenFrom: AdGuardAddressUse.OtherDevice?, val notRecognized: Boolean)

/** What to ask before linking; `null` = nothing. */
fun linkDoubts(use: AdGuardAddressUse, network: PhoneNetwork, dohPasswordOnly: Boolean?): AdGuardLinkDoubts? =
    AdGuardLinkDoubts(network, use as? AdGuardAddressUse.OtherDevice, notRecognized = dohPasswordOnly != false)
        .takeUnless { it.network == PhoneNetwork.Home && it.takenFrom == null && !it.notRecognized }

/** The user said yes to [asked], and the app looked again: is there nothing new to ask? */
fun AdGuardLinkDoubts?.isCoveredBy(asked: AdGuardLinkDoubts?): Boolean {
    if (this == null) return true
    if (asked == null) return false
    return (network == PhoneNetwork.Home || network == asked.network) &&
        (takenFrom == null || takenFrom == asked.takenFrom) &&
        (!notRecognized || asked.notRecognized)
}
