package org.rafee_m.dnshub.domain.account

/** How many accounts DNS Hub keeps at most (owner, 2026-11-28). */
const val MAX_ACCOUNTS = 20

/**
 * The DNS service an account belongs to. [storageValue] is what is written to disk: never rename it, or stored
 * accounts stop loading.
 */
enum class DnsService(val storageValue: String) {
    NEXTDNS("nextdns"),
    ADGUARD("adguard"),
    ;

    companion object {
        fun fromStorage(value: String?): DnsService? = entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * What the UI may know about one account: everything except its secret.
 *
 * @param email the sign-in e-mail, or `null` for an account added with an API key (the UI then shows
 *   "API Key Account").
 * @param profileId the profile (NextDNS) or server (AdGuard) this account manages; remembered per account, so
 *   switching accounts shows each one's own profile without touching Private DNS.
 * @param profileName its name when last seen, so the account list can show it without a network call.
 * @param signedIn false after the service refused the account's credential: the account stays listed and can sign
 *   in again.
 * @param hasAdGuardWebApi an AdGuard account signed in with e-mail and password: only then do the calls of AdGuard's own
 *   website work for it (an API key is refused there), so some screens can show more (D23).
 */
data class Account(
    val id: AccountId,
    val service: DnsService,
    val email: String?,
    val profileId: String?,
    val profileName: String?,
    val signedIn: Boolean,
    val hasAdGuardWebApi: Boolean = false,
) {
    /** The e-mail is personal data: it never ends up in a log line or crash report through `toString()`. */
    override fun toString(): String =
        "Account(id=${id.value}, service=$service, profileId=$profileId, signedIn=$signedIn)"
}
