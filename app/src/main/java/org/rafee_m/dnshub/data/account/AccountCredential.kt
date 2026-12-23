package org.rafee_m.dnshub.data.account

import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * The secret DNS Hub keeps for one account. A `sealed interface` lists every kind there is, so a `when` over it
 * must handle each one (the compiler refuses a missing case). Each `toString()` hides the secret.
 */
sealed interface AccountCredential {

    /** A NextDNS API key (typed by the user, or created by the password sign-in). Sent as `X-Api-Key`. */
    data class NextDnsApiKey(val key: String) : AccountCredential {
        override fun toString(): String = "NextDnsApiKey(****)"
    }

    /** An AdGuard DNS API key or OAuth token pair (its own `toString()` already hides the secret). */
    data class AdGuard(val value: AdGuardCredential) : AccountCredential {
        override fun toString(): String = "AdGuard($value)"
    }
}

/**
 * One account as it is kept on disk (inside one encrypted entry) and in memory. Only the account repository sees
 * this class; the rest of the app gets [Account], which has no secret.
 *
 * @param adGuardAccountId the `X-Account-Id` for an AdGuard account reached through another login (plan §3.2);
 *   `null` for the login's own account and for every NextDNS account.
 * @param credential `null` once the service refused it (the account is then "signed out" but stays listed).
 */
internal data class StoredAccount(
    val id: AccountId,
    val service: DnsService,
    val email: String?,
    val profileId: String?,
    val profileName: String?,
    val adGuardAccountId: Long?,
    val credential: AccountCredential?,
) {
    fun toAccount(): Account = Account(
        id = id,
        service = service,
        email = email,
        profileId = profileId,
        profileName = profileName,
        signedIn = credential != null,
        hasAdGuardWebApi = (credential as? AccountCredential.AdGuard)?.value is AdGuardCredential.OAuth,
    )

    override fun toString(): String =
        "StoredAccount(id=${id.value}, service=$service, profileId=$profileId, credential=$credential)"
}
