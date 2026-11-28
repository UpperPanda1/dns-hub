package org.rafee_m.dnshub.data.nextdns.api

import okhttp3.Interceptor
import okhttp3.Response
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * Labels every NextDNS request with the [AccountId] it belongs to (several-accounts design, approach A).
 *
 * The label is an OkHttp **request tag**: a value that travels with the request through every interceptor but is
 * never sent over the network. https://square.github.io/okhttp/5.x/okhttp/okhttp3/-request/tag.html
 *
 * It is set **once**, when the call starts: [account] is asked here, in an application interceptor (it runs before
 * redirects and retries), so a call keeps its account even if the user switches accounts while it is on the way.
 * The key interceptor and the expiry check then read the tag instead of asking "who is active now?".
 * A tag set earlier (by the caller) is kept.
 */
internal class NextDnsAccountTagInterceptor(
    private val account: () -> AccountId?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.tag(AccountId::class.java) != null) return chain.proceed(request)
        val id = account() ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().tag(AccountId::class.java, id).build())
    }
}
