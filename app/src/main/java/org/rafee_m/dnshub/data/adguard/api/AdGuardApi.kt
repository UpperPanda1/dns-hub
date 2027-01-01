package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The **official** AdGuard DNS API (`https://api.adguard-dns.io/oapi/…`, OpenAPI v1.17.4; docs/API.md §3.3).
 *
 * Retrofit turns this interface into HTTP calls: each annotation names the method and path, `@Query` adds
 * `?name=value` (a `null` argument is left out; a `List` is sent as repeated `name=a&name=b`, which AdGuard
 * accepts [live 2026-11-28]). Methods return `Response<T>` so the caller sees the status code and error body;
 * wrap every call as `adGuardApiCall { api.x().toAdGuardResult() }` to get an `ApiResult` (CLAUDE.md §8).
 * https://square.github.io/retrofit/
 *
 * Authentication and `X-Account-Id` are added by an interceptor (plan §3.3), not here. Only non-deprecated
 * endpoints appear (AG-5): lists use `/oapi/v2/`.
 *
 * Stats and the query log take **either** a `timespan` (`LAST_HOUR_1`, `LAST_HOUR_24`, `LAST_DAYS_7`,
 * `LAST_DAYS_30`, `LAST_DAYS_90`) **or** both `time_from_millis` and `time_to_millis` (a custom range); with a
 * timespan the two bounds are ignored (API v1.17.4).
 */
interface AdGuardApi {

    // --- account ---

    @GET("oapi/v1/user")
    suspend fun getUser(): Response<AdGuardUserDto>

    @GET("oapi/v1/accounts")
    suspend fun getAccounts(): Response<List<AdGuardAccessibleAccountDto>>

    @GET("oapi/v1/account/limits")
    suspend fun getAccountLimits(): Response<AdGuardAccountLimitsDto>

    @GET("oapi/v1/account/license")
    suspend fun getAccountLicense(): Response<AdGuardLicenseDto>

    // --- servers ---

    @GET("oapi/v2/dns_servers")
    suspend fun getDnsServers(
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("search") search: String? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
    ): Response<AdGuardDnsServerPageDto>

    @GET("oapi/v1/dns_servers/{id}")
    suspend fun getDnsServer(@Path("id") id: String): Response<AdGuardDnsServerDto>

    @POST("oapi/v1/dns_servers")
    suspend fun createDnsServer(@Body body: AdGuardDnsServerCreateDto): Response<AdGuardDnsServerDto>

    @PUT("oapi/v1/dns_servers/{id}")
    suspend fun renameDnsServer(@Path("id") id: String, @Body body: AdGuardDnsServerUpdateDto): Response<Unit>

    @DELETE("oapi/v1/dns_servers/{id}")
    suspend fun deleteDnsServer(@Path("id") id: String): Response<Unit>

    @GET("oapi/v1/dns_servers/{id}/settings")
    suspend fun getDnsServerSettings(@Path("id") id: String): Response<AdGuardDnsServerSettingsDto>

    /**
     * Sends only the changed nested field, e.g. `{"safebrowsing_settings":{"block_nrd":true}}`. A `JsonObject`
     * (not a DTO) because each write names a different field; the body builders are pure, tested functions.
     */
    @PUT("oapi/v1/dns_servers/{id}/settings")
    suspend fun updateDnsServerSettings(@Path("id") id: String, @Body body: JsonObject): Response<Unit>

    // --- devices ---

    @GET("oapi/v2/devices")
    suspend fun getDevices(
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("search") search: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): Response<AdGuardDevicePageDto>

    @GET("oapi/v1/devices/{id}")
    suspend fun getDevice(@Path("id") id: String): Response<AdGuardDeviceDto>

    @POST("oapi/v1/devices")
    suspend fun createDevice(@Body body: AdGuardDeviceCreateDto): Response<AdGuardDeviceDto>

    @PUT("oapi/v1/devices/{id}")
    suspend fun updateDevice(@Path("id") id: String, @Body body: AdGuardDeviceUpdateDto): Response<Unit>

    @DELETE("oapi/v1/devices/{id}")
    suspend fun deleteDevice(@Path("id") id: String): Response<Unit>

    /** The device's own dedicated IPv4 (plan-dependent; Starter: none) and IPv6 addresses (docs/API.md §3.3). */
    @GET("oapi/v1/devices/{id}/dedicated_addresses")
    suspend fun getDedicatedAddresses(@Path("id") id: String): Response<AdGuardDedicatedAddressesDto>

    @PUT("oapi/v1/devices/{id}/settings")
    suspend fun updateDeviceSettings(
        @Path("id") id: String,
        @Body body: AdGuardDeviceSettingsUpdateDto,
    ): Response<Unit>

    /**
     * DNS-over-HTTPS with authentication (device page "Authentication"): turn on, new password, turn off. The new
     * address (with the password inside) is read back from the device; never log it (AG-21).
     */
    @POST("oapi/v1/devices/{id}/doh_password")
    suspend fun enableDohPassword(@Path("id") id: String): Response<Unit>

    @PUT("oapi/v1/devices/{id}/doh_password/reset")
    suspend fun resetDohPassword(@Path("id") id: String): Response<Unit>

    /**
     * The device's DNS-over-HTTPS address as a signed profile for iPhone, iPad, Mac and Apple TV (about 12 KB). About 7,000 characters of exceptions fit
     * into the address; above that the answer is 414 [live 2027-01-01].
     */
    @GET("oapi/v1/devices/{id}/doh.mobileconfig")
    suspend fun getDohProfile(
        @Path("id") id: String,
        @Query("exclude_wifi_networks") wifi: List<String>,
        @Query("exclude_domain") domains: List<String>,
    ): Response<ResponseBody>

    /** The same with its DNS-over-TLS address. */
    @GET("oapi/v1/devices/{id}/dot.mobileconfig")
    suspend fun getDotProfile(
        @Path("id") id: String,
        @Query("exclude_wifi_networks") wifi: List<String>,
        @Query("exclude_domain") domains: List<String>,
    ): Response<ResponseBody>

    @DELETE("oapi/v1/devices/{id}/doh_password")
    suspend fun disableDohPassword(@Path("id") id: String): Response<Unit>

    // --- reference data ---

    @GET("oapi/v2/filter_lists")
    suspend fun getFilterLists(): Response<AdGuardFilterListPageDto>

    @GET("oapi/v1/web_services")
    suspend fun getWebServices(): Response<List<AdGuardWebServiceDto>>

    @GET("oapi/v1/parental_control_categories")
    suspend fun getParentalControlCategories(): Response<List<AdGuardCategoryIdDto>>

    // --- statistics (all accept the same filters) ---

    @GET("oapi/v1/stats/time")
    suspend fun getTimeStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
    ): Response<AdGuardTimeStatsDto>

    @GET("oapi/v1/stats/domains")
    suspend fun getDomainStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardStatsPageDto>

    /** Companies with requests and blocked counts (Statistics "Top companies"). */
    @GET("oapi/v1/stats/companies")
    suspend fun getCompanyStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardStatsPageDto>

    /** Adds domains count and top requested/blocked domain per company (Companies page). */
    @GET("oapi/v1/stats/companies/detailed")
    suspend fun getCompanyDetailedStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardStatsPageDto>

    @GET("oapi/v1/stats/countries")
    suspend fun getCountryStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardStatsPageDto>

    @GET("oapi/v1/stats/devices")
    suspend fun getDeviceStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardStatsPageDto>

    @GET("oapi/v1/stats/categories")
    suspend fun getCategoryStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
    ): Response<AdGuardCategoryStatsDto>

    @GET("oapi/v1/stats/filter_lists")
    suspend fun getFilterListStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
    ): Response<AdGuardBlockedByStatsDto>

    @GET("oapi/v1/stats/blocked_parental_categories")
    suspend fun getBlockedParentalCategoryStats(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
    ): Response<AdGuardBlockedByStatsDto>

    // --- query log ---

    @GET("oapi/v1/query_log")
    suspend fun getQueryLog(
        @Query("timespan") timespan: String? = null,
        @Query("time_from_millis") timeFromMillis: Long? = null,
        @Query("time_to_millis") timeToMillis: Long? = null,
        @Query("dns_servers") dnsServerIds: List<String>? = null,
        @Query("devices") deviceIds: List<String>? = null,
        @Query("countries") countries: List<String>? = null,
        @Query("companies") companies: List<String>? = null,
        @Query("statuses") statuses: List<String>? = null,
        @Query("categories") categories: List<String>? = null,
        @Query("search") search: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("cursor") cursor: String? = null,
    ): Response<AdGuardQueryLogDto>

    /** Clears the query log of the **whole account** (not one server); answers 202. */
    @DELETE("oapi/v1/query_log")
    suspend fun clearQueryLog(): Response<Unit>
}
