package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.JsonObject
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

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
     * Every filter takes several values; Retrofit repeats the parameter for each, which AdGuard accepts like the website's
     * comma-separated form [live 2026-12-23].
     *
     * @param statuses `FilteringActionStatus` values.
     * @param categories `CategoryType` values ("Type" on the website).
     * @param parentalCategories ids of the 25 parental categories.
     * @param timeFromMillis [timeToMillis] either one may be left out, unlike in the official API.
     * @param cursor `older_data_cursor` of the page before.
     * @param limit 1–1000.
     */
    @GET("api/v1/query_log/scrollable")
    suspend fun getQueryLog(
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("companies") companies: List<String>? = null,
        @Query("statuses") statuses: List<String>? = null,
        @Query("categories") categories: List<String>? = null,
        @Query("parental_filtering_categories") parentalCategories: List<String>? = null,
        @Query("search") search: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<AdGuardWebQueryLogDto>

    /** What was logged since [cursor] (`newer_data_cursor`), with the same filters but no period. */
    @GET("api/v1/query_log/scrollable/update")
    suspend fun getNewerQueryLog(
        @Query("cursor") cursor: String,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("companies") companies: List<String>? = null,
        @Query("statuses") statuses: List<String>? = null,
        @Query("categories") categories: List<String>? = null,
        @Query("parental_filtering_categories") parentalCategories: List<String>? = null,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<AdGuardWebQueryLogDto>

    /**
     * The Companies page: every company with requests, also those AdGuard has no name for. The log's company filter reads it too,
     * instead of the website's own list of choices, which is 1.28 MB: all 2,811 companies AdGuard knows.
     *
     * @param timespan needed; exact bounds are refused.
     * @param sort `QUERIES` or `BLOCKED`.
     * @param limit 1–1000.
     * @param cursor `page_cursor` of the page wanted. It keeps the first page's period (live 2026-12-24).
     */
    @GET("api/v1/stats/companies")
    suspend fun getCompanies(
        @Query("timespan") timespan: String,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("sort") sort: String = "QUERIES",
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardWebCompaniesDto>

    /**
     * The whole Statistics page in one answer: requests over time and the first five rows of every card. It needs a `timespan`
     * (`LAST_HOUR_1` … `LAST_DAYS_90`); exact bounds are refused.
     */
    @GET("api/v1/stats/general")
    suspend fun getStatistics(
        @Query("timespan") timespan: String,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
    ): Response<AdGuardWebStatsDto>

    /** Home's totals of the whole account with the period before. It ignores a server or device filter without saying so. */
    @GET("api/v1/stats/dashboard")
    suspend fun getDashboard(@Query("timespan") timespan: String): Response<AdGuardWebDashboardDto>

    /** The services Parental control can block, with their groups. */
    @GET("api/v1/dns_servers/settings/web_services")
    suspend fun getWebServices(): Response<List<AdGuardWebServiceGroupDto>>

    /** A server's Parental control. The app reads only its categories, which the official settings leave out. */
    @GET("api/v1/dns_servers/{id}/settings/parental")
    suspend fun getParentalSettings(@Path("id") serverId: String): Response<AdGuardWebParentalDto>

    /**
     * Blocks or unblocks one category: `{"id":"news","enabled":true}`. The others stay, and an id AdGuard doesn't know is refused (400). Not
     * so the official call: it replaces the whole list, and answers 200 to an unknown id with every category switched off (live 2026-12-27).
     */
    @PUT("api/v1/dns_servers/{id}/settings/parental/filtering_categories")
    suspend fun setBlockedCategory(@Path("id") serverId: String, @Body body: JsonObject): Response<Unit>

    /**
     * "Check a domain": what the server of device [deviceId] does with [domain]. It answers 503 for a name that Access settings refuse, and
     * "nothing" for a name that isn't one (live 2026-12-27).
     */
    @GET("api/v1/devices/{id}/filtering_info")
    suspend fun getFilteringInfo(@Path("id") deviceId: String, @Query("domain") domain: String): Response<AdGuardWebFilteringInfoDto>

    /** Fetches a list from its address and shows its first 512 characters. Nothing is stored. */
    @POST("api/v1/filters/custom/preview")
    suspend fun previewCustomList(@Body body: AdGuardWebListSourceDto): Response<AdGuardWebListPreviewDto>

    /** Adds a list to the **account**: 200 without a body. No server uses it until it is switched on there. */
    @POST("api/v1/filters/custom")
    suspend fun addCustomList(@Body body: AdGuardWebNewListDto): Response<Unit>

    /** Changes name or description; the address can't be changed. An unknown id is a 404. */
    @POST("api/v1/filters/custom/{id}")
    suspend fun changeCustomList(@Path("id") listId: String, @Body body: AdGuardWebListChangeDto): Response<Unit>

    /** Removes a list from the account, and with it from every server. */
    @DELETE("api/v1/filters/custom/{id}")
    suspend fun removeCustomList(@Path("id") listId: String): Response<Unit>

    /** Fetches all own lists again from their addresses; once an hour, then 429. */
    @POST("api/v1/filters/custom/sync")
    suspend fun updateCustomLists(): Response<Unit>

    /** Prepares a file with all of a server's settings. The answer says where it is, not what is in it: [getSettingsExport]. */
    @POST("api/v1/dns_servers/{id}/settings/export")
    suspend fun exportSettings(@Path("id") serverId: String): Response<AdGuardWebExportLinkDto>

    /**
     * The file itself. AdGuard's answer names this address, so it isn't among the website's own calls; [token] is the last part of it and nothing
     * else, so that no answer can send the app elsewhere. It needs no sign-in, and none is sent.
     */
    @GET("public_api/v1/settings/export/{token}")
    suspend fun getSettingsExport(@Path("token") token: String): Response<JsonObject>

    /**
     * Puts such a file in force. Never send one as it came: a switch it lacks goes **off**, and a category AdGuard doesn't know switches all of them
     * off (live 2026-12-29, docs/API.md §3.5 "Server actions, measured").
     */
    @Multipart
    @POST("api/v1/dns_servers/{id}/settings/import")
    suspend fun importSettings(@Path("id") serverId: String, @Part file: MultipartBody.Part): Response<Unit>

    /** Gives a server the settings of a new one. Its name, its devices and their addresses stay. */
    @PUT("api/v1/dns_servers/{id}/settings/reset")
    suspend fun resetSettings(@Path("id") serverId: String): Response<Unit>

    /**
     * Clears logs or statistics of one device, one server or the whole account; the other kind stays.
     *
     * @param mode `QUERY_LOG` or `STATS`. (`ALL` is what AdGuard takes when it is left out.)
     */
    @DELETE("api/v1/devices/{id}/clear_log_stats")
    suspend fun clearDevice(@Path("id") deviceId: String, @Query("mode") mode: String): Response<AdGuardWebOperationDto>

    /** See [clearDevice]. */
    @DELETE("api/v1/dns_servers/{id}/clear_log_stats")
    suspend fun clearServer(@Path("id") serverId: String, @Query("mode") mode: String): Response<AdGuardWebOperationDto>

    /** See [clearDevice]. */
    @DELETE("api/v1/account/clear_log_stats")
    suspend fun clearAccount(@Query("mode") mode: String): Response<AdGuardWebOperationDto>

    /** Whether a job that a clearing call started is done. */
    @GET("api/v1/operations/{id}")
    suspend fun getOperation(@Path("id") operationId: String): Response<AdGuardWebProgressDto>

    /**
     * Puts a profile for Apple devices on AdGuard's server and says where: for a device that can't be handed a file (an Apple TV), or that is somewhere else.
     * Each call makes a new one; it opens without a sign-in, still after the device was removed [live 2027-01-01].
     */
    @POST("api/v1/devices/{id}/mobile_config/download_link")
    suspend fun createProfileLink(@Path("id") deviceId: String, @Body body: AdGuardWebProfileRequestDto): Response<AdGuardWebProfileLinkDto>

    /**
     * Prepares the whole account's log as a ZIP file. The answer says where it is: [getLogExport]. The website sends an e-mail instead, once an hour.
     *
     * @param format `CSV` or `JSON`.
     */
    @POST("api/v1/query_log/download_link")
    suspend fun getLogExportLink(@Query("format") format: String): Response<AdGuardWebLogLinkDto>

    /**
     * The file itself, as it comes: a full log is too big to be kept in memory, so `@Streaming` hands the body over unread, and whoever gets it has to
     * close it. Like [getSettingsExport] it needs no sign-in, and none is sent; [token] is all that is taken from AdGuard's answer.
     * https://square.github.io/retrofit/2.x/retrofit/retrofit2/http/Streaming.html
     */
    @Streaming
    @GET("public_api/v1/query_log/download/{token}")
    suspend fun getLogExport(@Path("token") token: String, @Query("format") format: String): Response<ResponseBody>

    /** Removes every device of this server, and none of another one (live 2026-12-29; the website says "from your account"). */
    @DELETE("api/v1/dns_servers/{id}/devices_detailed")
    suspend fun removeDevices(@Path("id") serverId: String): Response<Unit>

    /** What the website's list of devices shows, requests and protocol included. Without `timespan` AdGuard answers 400. */
    @GET("api/v1/dns_servers/{id}/devices_detailed")
    suspend fun getDevicesInDetail(
        @Path("id") serverId: String,
        @Query("timespan") timespan: String,
        @Query("limit") limit: Int,
    ): Response<AdGuardWebDevicesDto>

    /** The login, its plan and its numbers; the official `account/limits` has all of them but the average per day. */
    @GET("api/v1/account")
    suspend fun getAccount(): Response<AdGuardWebAccountDto>

    /** The account's settings: its protection switch, what is kept and for how long, its time zone, the reports by e-mail. */
    @GET("api/v1/account/settings")
    suspend fun getAccountSettings(): Response<AdGuardWebAccountSettingsDto>

    /** Changes only the fields that are sent. AdGuard answers 200 without a body, also to a change that does nothing. */
    @PUT("api/v1/account/settings")
    suspend fun updateAccountSettings(@Body body: JsonObject): Response<Unit>

    /** The 518 time zones an account can have, by offset. */
    @GET("api/v1/account/timezones")
    suspend fun getTimezones(): Response<List<AdGuardWebTimezoneDto?>>

    /** One device with what belongs to its linked IP address (live 2027-01-01). */
    @GET("api/v1/devices/{id}")
    suspend fun getDevice(@Path("id") deviceId: String): Response<AdGuardWebDeviceDto>

    /** Unlinks the device's IP address, and removes its DDNS name. 200 also when there was none. */
    @DELETE("api/v1/devices/{id}/linked_ip")
    suspend fun deleteLinkedIp(@Path("id") deviceId: String): Response<Unit>

    /** The DDNS names of all devices of the account; a device says by `ddns_domain_id` which is its own. */
    @GET("api/v1/devices/ddns")
    suspend fun getDdns(): Response<List<AdGuardWebDdnsDto?>>

    /** Looks the device's DDNS name up now ("Fetch IP address"). 400 when it has none. */
    @POST("api/v1/devices/{id}/ddns")
    suspend fun postDdnsUpdate(@Path("id") deviceId: String): Response<Unit>

    /** Removes the name; the address stays linked. 200 also when there was none. */
    @DELETE("api/v1/devices/{id}/ddns")
    suspend fun deleteDdns(@Path("id") deviceId: String): Response<Unit>
}
