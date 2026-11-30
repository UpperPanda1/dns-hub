package org.rafee_m.dnshub.data.nextdns.api

import com.google.gson.JsonParser
import okhttp3.Interceptor
import okhttp3.Response
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * Notices that NextDNS refused a key (401, or 403 with `authRequired`) and reports **which account** and **which
 * key** it was, so only that account can be signed out, and only if that key is still its current one (CLAUDE.md
 * §11 "Expiry"; roadmap Task 2.2).
 *
 * The key is read from `response.networkResponse.request`: the key interceptor is a network interceptor and runs
 * after this one, so this interceptor's own request never has the header; the network response carries the request
 * exactly as it went out. A request without an account or key reports nothing.
 */
internal class NextDnsSessionExpiryInterceptor(
    private val onUnauthorized: (AccountId, String) -> Unit,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.requiresAuthentication()) {
            val account = chain.request().tag(AccountId::class.java)
            val keySent = response.networkResponse?.request?.header(API_KEY_HEADER)
            if (account != null && keySent != null) onUnauthorized(account, keySent)
        }
        return response
    }

    private fun Response.requiresAuthentication(): Boolean {
        if (code == 401) return true
        if (code != 403) return false

        val root = runCatching {
            JsonParser.parseString(peekBody(MAX_ERROR_BODY_BYTES).string()).asJsonObject
        }.getOrNull() ?: return false

        return NextDnsErrorParser.parse(root).any { problem ->
            problem.code.equals("authRequired", ignoreCase = true)
        }
    }

    private companion object {
        const val MAX_ERROR_BODY_BYTES = 8_192L
        const val API_KEY_HEADER = "X-Api-Key"
    }
}
