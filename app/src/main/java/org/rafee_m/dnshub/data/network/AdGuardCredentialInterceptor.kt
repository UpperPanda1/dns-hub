package org.rafee_m.dnshub.data.network

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId

/** The AdGuard API host. Credentials go only here (docs/API.md §1, CLAUDE.md §11). */
const val ADGUARD_API_HOST = "api.adguard-dns.io"

/**
 * Where the AdGuard credentials of each account come from. Implemented by the encrypted account store (plan
 * Slice 3); tests use an in-memory fake. Methods are **blocking** and are called on OkHttp threads.
 */
interface AdGuardCredentialSource {
    fun credential(accountId: AccountId): AdGuardCredential?

    /** The `X-Account-Id` to send for this account, or `null` for the login's own account. */
    fun adGuardAccountId(accountId: AccountId): Long?

    fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth)

    /** Signs the account out locally: AdGuard refused its credential. */
    fun expire(accountId: AccountId)
}

/**
 * A per-request note of which secret the credential interceptor actually sent (plan R1).
 *
 * Why it is needed: the token is attached by a **network** interceptor (so it is re-checked on every redirect),
 * but OkHttp hands the `Authenticator` the request as the app built it, before network interceptors ran (verified
 * in OkHttp 5.4.0's `BridgeInterceptor`). The authenticator therefore can't read the header it needs. The stamp is
 * a mutable object attached as a request tag; tags travel with the request, so both sides see the same object.
 */
class CredentialStamp {
    @Volatile
    var sentSecret: String? = null

    override fun toString(): String = "CredentialStamp(${if (sentSecret == null) "none" else "****"})"
}

/**
 * Adds the AdGuard credential of the request's account, and nothing anywhere else (AG-3).
 *
 * Rules:
 * - only when the host is **exactly** [allowedHost] (never `endsWith`/`contains`), checked again for every network
 *   attempt, so a redirect to another host loses the credential;
 * - only for requests tagged with an [AccountId] (`Request.Builder.tag(AccountId::class.java, id)`);
 * - official paths (`/oapi/…`) get `ApiKey <key>` or `Bearer <token>`; private dashboard paths (`/api/…`) get only
 *   a Bearer token, never an API key (plan R2: whether keys work there is unverified);
 * - any `Authorization`/`X-Account-Id` header set earlier is removed first, so nothing slips through.
 *
 * Added with `addNetworkInterceptor` (an OkHttp "network interceptor" sees each real HTTP request, including
 * redirects). https://square.github.io/okhttp/features/interceptors/
 */
class AdGuardCredentialInterceptor(
    private val credentials: AdGuardCredentialSource,
    private val allowedHost: String = ADGUARD_API_HOST,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val stamp = request.tag(CredentialStamp::class.java)
        stamp?.sentSecret = null
        val builder = request.newBuilder()
            .removeHeader("Authorization")
            .removeHeader("X-Account-Id")

        val account = request.tag(AccountId::class.java)
        if (request.url.host == allowedHost && account != null) {
            val credential = credentials.credential(account)
            val authorization = authorizationFor(credential, request)
            if (authorization != null) {
                builder.header("Authorization", authorization.header)
                stamp?.sentSecret = authorization.secret
                credentials.adGuardAccountId(account)?.let { builder.header("X-Account-Id", it.toString()) }
            }
        }
        return chain.proceed(builder.build())
    }

    private class Authorization(val header: String, val secret: String)

    private fun authorizationFor(credential: AdGuardCredential?, request: Request): Authorization? {
        val path = request.url.encodedPath
        val official = path.startsWith(OFFICIAL_PREFIX)
        val private = path.startsWith(PRIVATE_PREFIX)
        return when (credential) {
            null -> null
            is AdGuardCredential.ApiKey ->
                if (official) Authorization("ApiKey ${credential.key}", credential.key) else null
            is AdGuardCredential.OAuth ->
                if (official || private) {
                    Authorization("Bearer ${credential.accessToken}", credential.accessToken)
                } else {
                    null
                }
        }
    }

    internal companion object {
        const val OFFICIAL_PREFIX = "/oapi/"
        const val PRIVATE_PREFIX = "/api/"
    }
}
