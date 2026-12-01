package org.rafee_m.dnshub.data.network

import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardRefreshResult
import org.rafee_m.dnshub.domain.account.AccountId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * One lock per account, so token refreshes of one account happen one at a time while other accounts are not
 * blocked. Created once by the app-level owner of the HTTP client and passed in: never a global `object`
 * (CLAUDE.md §8, plan R5).
 */
class AdGuardRefreshLocks {
    private val locks = ConcurrentHashMap<AccountId, ReentrantLock>()

    fun forAccount(accountId: AccountId): ReentrantLock = locks.computeIfAbsent(accountId) { ReentrantLock() }
}

/**
 * Reacts to a 401 from AdGuard (AG-4, CLAUDE.md §11).
 *
 * OkHttp calls an `Authenticator` when a server answers 401; returning a request retries it, returning `null`
 * hands the 401 to the caller. It is a blocking callback on an OkHttp thread, so it uses a plain lock, never
 * coroutines or `runBlocking`. https://square.github.io/okhttp/recipes/#handling-authentication-kt-java
 *
 * At most one refresh per call: if the previous answer of this call was already a 401 (we retried and it still
 * fails), it gives up (review finding #2; the standard OkHttp recipe).
 *
 * Under the account's lock it re-reads the stored credential and compares it with the secret the request really
 * carried ([CredentialStamp], plan R1):
 * - stored credential differs from the one sent → another request already refreshed (AdGuard kills the old access
 *   token at once, docs/API.md §3.2) or the user signed in again: **retry**, no new refresh;
 * - same OAuth token on an official path → refresh **once**, store, retry; refresh refused → sign the account out;
 *   refresh failed (offline, server error) → give up but stay signed in;
 * - same API key on an official path → sign the account out (a key can't be refreshed);
 * - private dashboard path (`/api/…`) with a token that is **not yet expired** by its `expires_in` time → give up,
 *   never refresh, never sign out (plan R2): a 401 there may only mean the private API changed;
 * - private path with a token **past** its expiry time → refresh like an official path (plan §0.7 C2). Without
 *   this, a screen whose first call is private (Home, Stats) would never refresh a week-old token. A refusal of
 *   that refresh comes from the official token endpoint, so it signs the account out as on an official path; the
 *   private 401 itself never does. If the phone's clock runs ahead, a broken private API costs at most one extra
 *   refresh per call (the "previous answer was already a 401" rule stops it).
 *
 * @param refresh exchanges a refresh token, blocking; production: `AdGuardAuthRepository::refreshBlocking` on a
 *   client without this authenticator.
 * @param clock current time in milliseconds, compared with `AdGuardCredential.OAuth.expiresAtMillis`; injected so
 *   tests control it (CLAUDE.md §9).
 */
class AdGuardTokenAuthenticator(
    private val credentials: AdGuardCredentialSource,
    private val locks: AdGuardRefreshLocks,
    private val refresh: (refreshToken: String) -> AdGuardRefreshResult,
    private val allowedHost: String = ADGUARD_API_HOST,
    private val clock: () -> Long = System::currentTimeMillis,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        if (request.url.host != allowedHost) return null
        val account = request.tag(AccountId::class.java) ?: return null
        // No stamp = the request wasn't made through the per-account client (AdGuardRequestTagInterceptor):
        // without knowing what was sent, neither refreshing nor signing out is safe.
        val sent = request.tag(CredentialStamp::class.java)?.sentSecret ?: return null
        if (response.priorResponse?.code == 401) return null
        val official = request.url.encodedPath.startsWith(AdGuardCredentialInterceptor.OFFICIAL_PREFIX)

        return locks.forAccount(account).withLock {
            when (val current = credentials.credential(account)) {
                null -> null
                is AdGuardCredential.ApiKey -> when {
                    current.key != sent -> retry(request)
                    official -> null.also { credentials.expire(account) }
                    else -> null
                }
                is AdGuardCredential.OAuth -> when {
                    current.accessToken != sent -> retry(request)
                    !official && clock() < current.expiresAtMillis -> null
                    else -> refreshAndRetry(account, current, request)
                }
            }
        }
    }

    private fun refreshAndRetry(account: AccountId, current: AdGuardCredential.OAuth, request: Request): Request? =
        when (val result = refresh(current.refreshToken)) {
            is AdGuardRefreshResult.Refreshed -> {
                credentials.replaceToken(account, result.credential)
                retry(request)
            }
            AdGuardRefreshResult.Rejected -> null.also { credentials.expire(account) }
            AdGuardRefreshResult.Failed -> null
        }

    /** The credential interceptor attaches the stored credential again when the copy is sent. */
    private fun retry(request: Request): Request = request.newBuilder().build()

}
