package org.rafee_m.dnshub.domain.adguard

/**
 * How this phone relates to an AdGuard device of the account being configured (plan 2026-12-13, Task 2). Decides
 * the "This phone" chip on the Devices list and the "Use on this phone" button on a device page, like NextDNS's
 * `PhoneProfileUse`. Only "Use on this phone" writes Private DNS (owner decision S3).
 */
enum class AdGuardPhoneDeviceUse {
    /** The phone's Private DNS is set to this device: "This phone", no button. */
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
