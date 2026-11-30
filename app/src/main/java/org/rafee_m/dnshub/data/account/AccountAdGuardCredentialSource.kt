package org.rafee_m.dnshub.data.account

import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.network.AdGuardCredentialSource
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * The account store as the AdGuard HTTP layer needs it (`AdGuardCredentialInterceptor`,
 * `AdGuardTokenAuthenticator`). All four calls run on OkHttp threads and may block; none throws (the store keeps
 * decrypted accounts in memory, and a failed write is reported by a `false`, not an exception).
 *
 * The authenticator already compares the secret it sent with [credential] under its per-account lock before it
 * calls [expire], so [expire] simply drops the account's current credential.
 */
class AccountAdGuardCredentialSource(private val accounts: AccountRepository) : AdGuardCredentialSource {

    override fun credential(accountId: AccountId): AdGuardCredential? =
        (accounts.credential(accountId) as? AccountCredential.AdGuard)?.value

    override fun adGuardAccountId(accountId: AccountId): Long? = accounts.adGuardAccountId(accountId)

    /** Stores a refreshed token pair (only for an AdGuard account; anything else is left alone). */
    override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) {
        if (credential(accountId) == null) return
        accounts.replaceCredentialBlocking(accountId, AccountCredential.AdGuard(new))
    }

    override fun expire(accountId: AccountId) {
        val current = accounts.credential(accountId) as? AccountCredential.AdGuard ?: return
        accounts.expireBlocking(accountId, current)
    }
}
