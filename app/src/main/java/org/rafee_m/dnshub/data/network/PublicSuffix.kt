package org.rafee_m.dnshub.data.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Whether anybody can register names directly under [domain] (`com`, `co.uk`, `github.io`), by the public suffix list
 * that OkHttp brings along (https://publicsuffix.org; https://square.github.io/okhttp/5.x/okhttp/okhttp3/-http-url/top-private-domain.html).
 *
 * The first call reads that list from the app's files: call it off the main thread. When the list can't be read the answer
 * is `false`: a missing list must not take the user's choices away.
 */
fun isPublicSuffix(domain: String): Boolean {
    val url = "https://$domain/".toHttpUrlOrNull() ?: return false
    return try {
        url.topPrivateDomain() == null
    } catch (_: IllegalStateException) {
        false
    }
}

/**
 * The part of [domain] somebody registered: `signal.org` for `grpc.chat.signal.org`, `bbc.co.uk` for `www.bbc.co.uk`. That is how AdGuard
 * calls a company it has no name for (right for 264 of 269, live 2026-12-24). The whole [domain] when there is no such part or the list can't
 * be read; spelled as it came. Call it off the main thread, like [isPublicSuffix].
 */
fun siteOf(domain: String): String {
    val site = try {
        "https://$domain/".toHttpUrlOrNull()?.topPrivateDomain()
    } catch (_: IllegalStateException) {
        null
    } ?: return domain
    // Cut from what came, not from OkHttp's answer: that one spells an international name as `xn--…`, the log doesn't.
    return domain.split('.').takeLast(site.count { it == '.' } + 1).joinToString(".")
}
