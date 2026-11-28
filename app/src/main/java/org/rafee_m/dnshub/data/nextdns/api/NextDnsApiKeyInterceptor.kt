package org.rafee_m.dnshub.data.nextdns.api

import okhttp3.Interceptor
import okhttp3.Response
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * Adds `X-Api-Key` with the key of the request's own account. A **network** interceptor (`addNetworkInterceptor`):
 * OkHttp runs it for every real request, including each redirect, so the host is checked again and a redirect to
 * another host loses the key.
 */
internal class NextDnsApiKeyInterceptor(
    private val apiKeyProvider: (AccountId) -> String?,
    private val allowedHosts: Set<String>,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val builder = originalRequest.newBuilder()
            .removeHeader(API_KEY_HEADER)

        apiKeyFor(originalRequest.url.host, originalRequest.tag(AccountId::class.java))?.let { key ->
            builder.header(API_KEY_HEADER, key)
        }

        return chain.proceed(builder.build())
    }

    /**
     * The key to send: only to an allowed host (exact match, CLAUDE.md §11) and only for a request that belongs to
     * an account (tagged by [NextDnsAccountTagInterceptor]); then that account's key.
     */
    internal fun apiKeyFor(host: String, account: AccountId?): String? {
        if (host !in allowedHosts || account == null) return null
        return apiKeyProvider(account)
    }

    private companion object {
        const val API_KEY_HEADER = "X-Api-Key"
    }
}
