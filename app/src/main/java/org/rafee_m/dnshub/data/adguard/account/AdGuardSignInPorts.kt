package org.rafee_m.dnshub.data.adguard.account

import org.rafee_m.dnshub.data.account.AccountAdmission
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.SaveSignInResult
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardSignInOutcome
import org.rafee_m.dnshub.data.network.FixedAdGuardCredentialSource
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

// The three things the AdGuard sign-in needs, each as a small interface ("port"). The ViewModel only sees these, so
// its JVM test passes hand-written fakes (CLAUDE.md §10 "Fakes, not mocks"); the app passes the real classes:
// AdGuardAuthRepository, AccountRepository and ApiAdGuardSignInProbe.

/** Password sign-in and token revocation (implemented by `AdGuardAuthRepository`). */
interface AdGuardSignInAuth {
    suspend fun signInWithPassword(email: String, password: String, code: String?): AdGuardSignInOutcome
    suspend fun revoke(refreshToken: String): ApiResult<Unit>
}

/** Where a finished sign-in is kept (implemented by `AccountRepository`). */
interface AdGuardAccountStore {
    /** An account already on this phone (its e-mail and the server it configures), or `null`. */
    fun account(id: AccountId): Account?

    fun admission(service: DnsService, email: String?, credential: AccountCredential?, target: AccountId?): AccountAdmission

    suspend fun saveSignIn(
        service: DnsService,
        email: String?,
        credential: AccountCredential,
        activate: Boolean,
        target: AccountId?,
    ): SaveSignInResult

    suspend fun setProfile(id: AccountId, profileId: String?, profileName: String?)
}

/** Reads for a credential that isn't stored yet: the login's e-mail and its servers. */
interface AdGuardSignInProbe {
    suspend fun email(): ApiResult<String?>
    suspend fun servers(): ApiResult<List<AdGuardServer>>

    /** The credential now: a token refreshed while probing replaces the one signed in with; `null` if refused. */
    fun credential(): AdGuardCredential?
}

/** The real probe: the AdGuard API built for [source] (`ApiClient.adGuardProbeApi`). */
class ApiAdGuardSignInProbe(
    private val api: AdGuardApi,
    private val source: FixedAdGuardCredentialSource,
) : AdGuardSignInProbe {
    override suspend fun email(): ApiResult<String?> = api.signInEmail()
    override suspend fun servers(): ApiResult<List<AdGuardServer>> = api.allServers()
    override fun credential(): AdGuardCredential? = source.current()
}
