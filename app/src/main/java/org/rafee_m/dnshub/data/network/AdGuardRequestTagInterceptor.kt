package org.rafee_m.dnshub.data.network

import okhttp3.Interceptor
import okhttp3.Response
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * Marks every request of one account's AdGuard client with that account's [AccountId] and a fresh
 * [CredentialStamp] (review finding #1, plan §3.3).
 *
 * Why an **application** interceptor (`addInterceptor`): OkHttp runs application interceptors before its own
 * retry-and-redirect layer, so the tags are on the request that the token `Authenticator` later receives. The
 * credential itself is added later, by the **network** interceptor, which sees every real request.
 *
 * How it is used (Slice 3): one OkHttp client per account, made with
 * `sharedClient.newBuilder().addInterceptor(AdGuardRequestTagInterceptor(id)).build()` (shares the connection pool
 * and threads), and one Retrofit `AdGuardApi` on it. So the API methods need no `@Tag` parameter.
 * https://square.github.io/okhttp/features/interceptors/
 */
class AdGuardRequestTagInterceptor(private val accountId: AccountId) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val tagged = request.newBuilder()
            .tag(AccountId::class.java, request.tag(AccountId::class.java) ?: accountId)
            .tag(CredentialStamp::class.java, CredentialStamp())
            .build()
        return chain.proceed(tagged)
    }
}
