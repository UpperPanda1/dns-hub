package org.rafee_m.dnshub.data.adguard.web

import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * The calls AdGuard's own web dashboard makes (`/api/v1/…`), on the same host as the official [AdGuardApi]
 * (docs/API.md §3.9; decisions D16 and D23). **Every** private call of the app is declared here and nowhere else.
 *
 * They are undocumented: AdGuard can change them without notice. So each use has a way back (the official call, or the
 * website), `AdGuardWebApiPathsTest` compares every path here with the snapshot in `tools/adguard-api/`, and the DTOs
 * (this package, kept from R8 in `proguard-rules.pro`) treat every field as possibly missing.
 *
 * Only accounts signed in with e-mail and password can use them (`Account.hasAdGuardWebApi`): the credential
 * interceptor never sends an API key to a private path.
 */
interface AdGuardWebApi {

    /**
     * The Query log page's list, newest first. Without a period it starts at the newest request whatever its age.
     *
     * @param statuses `FilteringActionStatus` values; Retrofit repeats the parameter for each, which AdGuard accepts
     *   like the website's comma-separated form [live 2026-12-23].
     * @param cursor `older_data_cursor` of the page before.
     * @param limit 1–1000.
     */
    @GET("api/v1/query_log/scrollable")
    suspend fun getQueryLog(
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("statuses") statuses: List<String>? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<AdGuardWebQueryLogDto>
}
