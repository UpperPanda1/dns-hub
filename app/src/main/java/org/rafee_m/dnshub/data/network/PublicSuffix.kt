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
