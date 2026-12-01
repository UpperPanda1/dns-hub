package org.rafee_m.dnshub.domain.nextdns

/**
 * How this phone relates to the NextDNS profile being configured on the NextDNS settings page (Slice 5).
 * Choosing a profile there only chooses what to configure; this decides whether the "Use on this phone" button is
 * offered (owner decisions S2, S3, 2026-12-01).
 */
enum class PhoneProfileUse {
    /** The account has no profile chosen yet: nothing to put on the phone. */
    NoConfiguredProfile,

    /** The phone's Private DNS is set to this profile: "This phone uses this profile", no button. */
    UsesThisProfile,

    /** The phone uses another profile, another provider, or nothing: offer "Use on this phone". */
    UsesOther,
}

/**
 * Decides [PhoneProfileUse] from the phone's **setting**, not from the live network test on the same card (that test
 * can differ, e.g. behind a VPN, and keeps its role as the status line).
 *
 * The phone uses the profile only if its provider is NextDNS **and** the profile in the saved hostname is the
 * configured one: the saved NextDNS hostname stays stored after switching the phone to another provider (e.g.
 * Cloudflare), so on its own it would wrongly say "uses this profile".
 *
 * @param configuredProfileId the profile the active account configures (`NextDnsProfileRepository.currentProfileId`).
 * @param providerIsNextDns the phone's Private DNS selection is the NextDNS provider.
 * @param phoneProfileId the profile in the saved hostname (`NextDnsProfileRepository.privateDnsProfileId`).
 */
fun phoneProfileUse(
    configuredProfileId: String?,
    providerIsNextDns: Boolean,
    phoneProfileId: String?,
): PhoneProfileUse = when {
    configuredProfileId == null -> PhoneProfileUse.NoConfiguredProfile
    providerIsNextDns && phoneProfileId == configuredProfileId -> PhoneProfileUse.UsesThisProfile
    else -> PhoneProfileUse.UsesOther
}
