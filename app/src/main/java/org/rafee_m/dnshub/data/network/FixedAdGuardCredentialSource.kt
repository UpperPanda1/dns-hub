package org.rafee_m.dnshub.data.network

import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * A credential source holding **one** credential in memory, for the sign-in's probe client
 * (`ApiClient.adGuardProbeApi`).
 *
 * Why: during sign-in the app must check a pasted API key, and read the e-mail and the servers, **before** anything
 * is stored (a wrong key must never end up in the encrypted account store). The probe uses the very same client
 * factory as a stored account ([adGuardAccountClient]), so it gets the same host allow-list, headers and refresh
 * handling; only the place the credential comes from differs. Every account id asks for the same credential: a
 * probe client is built for one sign-in and dropped afterwards.
 *
 * `@Volatile`: OkHttp calls these methods on its own worker threads, so a write on one thread must be visible to a
 * read on another. https://kotlinlang.org/docs/shared-mutable-state-and-concurrency.html
 */
class FixedAdGuardCredentialSource(initial: AdGuardCredential) : AdGuardCredentialSource {

    @Volatile
    private var credential: AdGuardCredential? = initial

    /** The credential now (a refresh may have replaced it), or `null` once AdGuard refused it. */
    fun current(): AdGuardCredential? = credential

    override fun credential(accountId: AccountId): AdGuardCredential? = credential

    /** The login's own account: the probe never sends `X-Account-Id` (D17). */
    override fun adGuardAccountId(accountId: AccountId): Long? = null

    override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) {
        credential = new
    }

    override fun expire(accountId: AccountId) {
        credential = null
    }
}
