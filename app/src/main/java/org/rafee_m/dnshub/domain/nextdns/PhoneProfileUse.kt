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

/** What [profileRemovalEffect] does to the saved NextDNS hostname and to this phone's Private DNS. */
enum class SavedHostnameChange {
    /** The saved hostname names another profile (or none): nothing changes. */
    Keep,

    /**
     * This phone uses the removed profile: Private DNS moves to the fallback profile, or off NextDNS when no profile
     * remains.
     */
    MovePhone,

    /**
     * Only the saved hostname names the removed profile; the phone uses another provider. The saved hostname moves to
     * the fallback (or is cleared), so choosing NextDNS again later doesn't bring back a deleted profile; Private DNS
     * is not touched (owner decision S3: only "Use on this phone" puts a profile on the phone).
     */
    MoveSavedOnly,
}

/**
 * The outcome of removing (deleting or leaving) a NextDNS profile of the active account.
 *
 * @property fallbackProfileId the profile to move to: the one the account configures if it remains, else the first
 *   remaining one; `null` when no profile remains.
 * @property forgetConfigured the active account configured the removed profile; it now configures [fallbackProfileId].
 */
data class ProfileRemovalEffect(
    val fallbackProfileId: String?,
    val savedHostname: SavedHostnameChange,
    val forgetConfigured: Boolean,
)

/**
 * Decides what removing [removedProfileId] changes (plan 2026-12-13, Task 0). Whether the phone uses the removed
 * profile is the same rule as the "Use on this phone" row ([phoneProfileUse]): the provider must be NextDNS **and**
 * the saved hostname must name the profile. The saved hostname alone isn't enough: it stays saved after the phone
 * switches to another provider.
 *
 * Profile ids are unique across NextDNS accounts, so a hostname that names another account's profile is never
 * mistaken for the removed one.
 *
 * @param configuredProfileId the profile the active account configures (`NextDnsProfileRepository.currentProfileId`).
 * @param providerIsNextDns the phone's Private DNS selection is the NextDNS provider.
 * @param savedProfileId the profile in the saved NextDNS hostname (`NextDnsProfileRepository.privateDnsProfileId`).
 * @param remainingProfileIds the account's profiles after the removal, in list order.
 */
fun profileRemovalEffect(
    removedProfileId: String,
    configuredProfileId: String?,
    providerIsNextDns: Boolean,
    savedProfileId: String?,
    remainingProfileIds: List<String>,
): ProfileRemovalEffect {
    val remaining = remainingProfileIds.filterNot { it == removedProfileId }
    val fallback = configuredProfileId?.takeIf { it in remaining } ?: remaining.firstOrNull()
    val savedHostname = when {
        phoneProfileUse(removedProfileId, providerIsNextDns, savedProfileId) == PhoneProfileUse.UsesThisProfile ->
            SavedHostnameChange.MovePhone

        savedProfileId == removedProfileId -> SavedHostnameChange.MoveSavedOnly
        else -> SavedHostnameChange.Keep
    }
    return ProfileRemovalEffect(
        fallbackProfileId = fallback,
        savedHostname = savedHostname,
        forgetConfigured = configuredProfileId == removedProfileId,
    )
}
