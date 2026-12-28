package org.rafee_m.dnshub.domain.adguard

/**
 * How this phone relates to an AdGuard device of the account being configured (plan 2026-12-13, Task 2). Decides
 * the "This phone" chip on the Devices list and the "Use on this phone" button on a device page, like NextDNS's
 * `PhoneProfileUse`. Only "Use on this phone" writes Private DNS (owner decision S3).
 */
enum class AdGuardPhoneDeviceUse {
    /**
     * This device is the one chosen for the phone: "This phone", no button. That is a **saved choice**: with Private DNS off the phone
     * doesn't use it, so whatever says more than that goes through [adGuardPhoneLine].
     */
    ThisDevice,

    /** The phone uses another device of the same account: offer "Use on this phone". */
    OtherDevice,

    /** The phone uses another provider (NextDNS, a public server, a custom hostname, or nothing). */
    NotAdGuard,

    /**
     * The phone uses an AdGuard device this account doesn't list: one removed on the website, or a device of
     * **another** AdGuard login added in DNS Hub. DNS Hub can't tell these apart from one account's list, so it only
     * says so; it never changes Private DNS for it.
     */
    UnknownDevice,
}

/**
 * Decides [AdGuardPhoneDeviceUse] from the phone's **setting**: the provider must be the AdGuard account provider,
 * and the saved AdGuard hostname is compared with the device's. The saved hostname alone isn't enough: it stays saved
 * after the phone switches to another provider. Hostnames compare without case (DNS names are case-insensitive).
 *
 * @param deviceHost the Private DNS hostname of the device on screen, or `null` for the Devices list as a whole.
 * @param providerIsAdGuardAccount the phone's selection is `DnsProviderCatalog.ADGUARD_ACCOUNT`.
 * @param phoneHost the saved AdGuard hostname (`ProviderSelectionRepository.enhancedHostname(ADGUARD_ACCOUNT)`).
 * @param accountDeviceHosts the Private DNS hostnames of this account's devices.
 */
fun adGuardPhoneDeviceUse(
    deviceHost: String?,
    providerIsAdGuardAccount: Boolean,
    phoneHost: String?,
    accountDeviceHosts: Collection<String>,
): AdGuardPhoneDeviceUse = when {
    !providerIsAdGuardAccount -> AdGuardPhoneDeviceUse.NotAdGuard
    phoneHost == null -> AdGuardPhoneDeviceUse.UnknownDevice
    deviceHost != null && phoneHost.equals(deviceHost, ignoreCase = true) -> AdGuardPhoneDeviceUse.ThisDevice
    accountDeviceHosts.any { it.equals(phoneHost, ignoreCase = true) } -> AdGuardPhoneDeviceUse.OtherDevice
    else -> AdGuardPhoneDeviceUse.UnknownDevice
}

/** What a device's page says about this phone, in the order of what the user has to know first. */
enum class AdGuardPhoneLine {
    /** This phone's device, but it takes only DNS-over-HTTPS with a password, which Private DNS can't send. */
    UsesItClosed,

    /** This phone sends its requests to this device now. */
    UsesIt,

    /** Chosen for this phone, but Android's Private DNS is off or set to something else. */
    NotOn,

    /** Chosen for this phone; whether Private DNS is on the app doesn't know (dashboard-only mode). */
    Chosen,

    /** AdGuard sent no address that Android could use. */
    NoHostname,

    /** Another phone could use it, but not with Private DNS: see [UsesItClosed]. */
    Closed,
    NeedsPermission,
    UsesOther,
}

/**
 * Decides [AdGuardPhoneLine].
 *
 * @param thisDevice [AdGuardPhoneDeviceUse.ThisDevice].
 * @param privateDnsOn Android uses the phone's choice right now; `null` where the app doesn't manage it.
 * @param closed the device accepts only DNS-over-HTTPS with a password.
 */
fun adGuardPhoneLine(
    thisDevice: Boolean,
    privateDnsOn: Boolean?,
    closed: Boolean,
    hasHostname: Boolean,
    canControlPrivateDns: Boolean,
): AdGuardPhoneLine = when {
    thisDevice && closed -> AdGuardPhoneLine.UsesItClosed
    thisDevice -> when (privateDnsOn) {
        true -> AdGuardPhoneLine.UsesIt
        false -> AdGuardPhoneLine.NotOn
        null -> AdGuardPhoneLine.Chosen
    }
    !hasHostname -> AdGuardPhoneLine.NoHostname
    closed -> AdGuardPhoneLine.Closed
    !canControlPrivateDns -> AdGuardPhoneLine.NeedsPermission
    else -> AdGuardPhoneLine.UsesOther
}
