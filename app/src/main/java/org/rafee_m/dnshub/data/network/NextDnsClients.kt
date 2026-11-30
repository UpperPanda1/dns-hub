package org.rafee_m.dnshub.data.network

import okhttp3.OkHttpClient
import org.rafee_m.dnshub.data.nextdns.api.NextDnsAccountTagInterceptor
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApiKeyInterceptor
import org.rafee_m.dnshub.data.nextdns.api.NextDnsSessionExpiryInterceptor
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * An authenticated NextDNS client: [base] (shared connection pool, threads, User-Agent) plus, in this order,
 * 1. the account tag ([account] is asked when a call starts: "the active account" for the app's main client, a fixed
 *    id for a client made for one account),
 * 2. the expiry check (an application interceptor that needs the tag, so it comes after it),
 * 3. the key, as a network interceptor, for [allowedHosts] only.
 *
 * `newBuilder()` shares [base]'s connection pool and dispatcher, so extra clients cost almost nothing.
 * https://square.github.io/okhttp/features/interceptors/
 */
internal fun nextDnsAccountClient(
    base: OkHttpClient,
    account: () -> AccountId?,
    apiKey: (AccountId) -> String?,
    onUnauthorized: (AccountId, String) -> Unit,
    allowedHosts: Set<String>,
): OkHttpClient = base.newBuilder()
    .addInterceptor(NextDnsAccountTagInterceptor(account))
    .addInterceptor(NextDnsSessionExpiryInterceptor(onUnauthorized))
    .addNetworkInterceptor(NextDnsApiKeyInterceptor(apiKey, allowedHosts))
    .build()
