package org.rafee_m.dnshub.data.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.rafee_m.dnshub.data.adguard.auth.AdGuardRefreshResult
import org.rafee_m.dnshub.domain.account.AccountId

/** AdGuard's host for linking an IP address (docs/API.md §1). Like the app's other hosts it is written here, never taken from an answer. */
internal const val ADGUARD_LINK_BASE_URL = "https://linkip.adguard-dns.com/"

/** The `User-Agent` DNS Hub sends to AdGuard (plan R20): the app's name and version, nothing personal. */
internal fun adGuardUserAgent(versionName: String): String = "DNSHub/$versionName (Android)"

/**
 * Sets the headers every AdGuard request carries, whoever made the client:
 * - `User-Agent` = [userAgent], **replacing** the desktop-Chrome string the shared base client sets for NextDNS's
 *   dashboard login (plan R20: the official API has no reason to see a browser). `header()` replaces a header that
 *   is already there, and this interceptor runs after the base client's (`newBuilder()` appends), so it wins;
 * - `Accept-Language` = the app's language, so AdGuard names filter lists in it [live 2026-11-28, F12]; left out
 *   when [language] gives nothing. [language] is asked per request, so a language change in the app applies at once.
 */
internal class AdGuardHeadersInterceptor(
    private val userAgent: String,
    private val language: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val builder = chain.request().newBuilder().header("User-Agent", userAgent)
        val tag = language()?.trim()
        if (tag.isNullOrEmpty()) builder.removeHeader("Accept-Language") else builder.header("Accept-Language", tag)
        return chain.proceed(builder.build())
    }
}

/**
 * The AdGuard client for one account (plan §3.3, §0.7 Slice 3e): [base] (shared connection pool, threads,
 * timeouts) plus, in this order,
 * 1. [AdGuardRequestTagInterceptor] (application interceptor): tags every call with [account] and a fresh
 *    [CredentialStamp]. It must be an application interceptor so the tags are on the request the authenticator
 *    later receives (OkHttp hands the authenticator the request from before the network interceptors ran);
 * 2. [headers] (application interceptor): User-Agent and Accept-Language;
 * 3. [AdGuardCredentialInterceptor] (**network** interceptor): adds the credential for [allowedHost] only, checked
 *    again on every redirect (CLAUDE.md §11);
 * 4. [AdGuardTokenAuthenticator]: on a 401, refreshes once per account at a time and retries.
 *
 * [locks] must be **the app's one** [AdGuardRefreshLocks]: `ApiClient` keeps only the last account's client, so
 * asking for A, then B, then A again builds a second client for A while calls of the first may still run. With
 * different lock sets both could refresh, and AdGuard kills the previous access token on every refresh
 * (docs/API.md §3.2).
 *
 * [allowedScheme] and [allowedPort] exist for tests (MockWebServer speaks plain `http` on a random port).
 * https://square.github.io/okhttp/features/interceptors/
 */
internal fun adGuardAccountClient(
    base: OkHttpClient,
    account: AccountId,
    credentials: AdGuardCredentialSource,
    locks: AdGuardRefreshLocks,
    refresh: (refreshToken: String) -> AdGuardRefreshResult,
    headers: AdGuardHeadersInterceptor,
    allowedHost: String = ADGUARD_API_HOST,
    allowedScheme: String = "https",
    allowedPort: Int = 443,
): OkHttpClient = base.newBuilder()
    .addInterceptor(AdGuardRequestTagInterceptor(account))
    .addInterceptor(headers)
    .addNetworkInterceptor(AdGuardCredentialInterceptor(credentials, allowedHost, allowedScheme, allowedPort))
    .authenticator(AdGuardTokenAuthenticator(credentials, locks, refresh, allowedHost))
    .build()

/**
 * The client for AdGuard's sign-in endpoints (`AdGuardAuthApi`): [base] plus [headers] only. It has **no**
 * credential interceptor and **no** authenticator, so a refresh request can never trigger another refresh, and a
 * 401 from the sign-in endpoint reaches the sign-in code as an answer (plan §3.3).
 */
internal fun adGuardAuthClient(base: OkHttpClient, headers: AdGuardHeadersInterceptor): OkHttpClient =
    base.newBuilder()
        .addInterceptor(headers)
        .build()

/**
 * The client for AdGuard's host that links IP addresses (`AdGuardLinkIpApi`): as [adGuardAuthClient] without any credential of the account, and it
 * follows **no redirect**. The path of these requests holds a token, and a redirect would hand it to whoever is named there.
 */
internal fun adGuardLinkClient(base: OkHttpClient, headers: AdGuardHeadersInterceptor): OkHttpClient =
    base.newBuilder()
        .addInterceptor(headers)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
