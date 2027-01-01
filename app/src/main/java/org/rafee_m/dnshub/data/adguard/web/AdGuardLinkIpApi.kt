package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * AdGuard's host for linking an IP address, `https://linkip.adguard-dns.com` (docs/API.md §1 and §3.9; allowed by the owner 2026-12-31, LI1).
 *
 * A host of its own because it has to be reached over IPv4: AdGuard links the address the request **comes from**. It knows no sign-in; the token in
 * the path says which device is meant. So these calls carry no credential of the account, and no redirect is followed (`adGuardLinkClient`).
 *
 * A `GET` of the link itself would link too. It isn't declared here, so that nothing can link by looking.
 */
interface AdGuardLinkIpApi {

    /** Which address this phone has, and whether it is free. Changes nothing. */
    @GET("linkip/{device}/{token}/status")
    suspend fun getStatus(@Path("device") deviceId: String, @Path("token") token: String): Response<AdGuardLinkStatusDto>

    /** Links the address this request comes from. AdGuard says 200 also when another device loses it. */
    @POST("linkip/{device}/{token}")
    suspend fun postLink(@Path("device") deviceId: String, @Path("token") token: String): Response<Unit>

    /** Gives the device a DDNS name, in place of an older one, and links its address at once. The name has to point to the address of this request. */
    @POST("ddns/{device}/{token}/{name}")
    suspend fun postDdns(@Path("device") deviceId: String, @Path("token") token: String, @Path("name") name: String): Response<AdGuardDdnsAnswerDto>
}

data class AdGuardLinkStatusDto(
    @SerializedName("client_ip") val address: String? = null,
    @SerializedName("busy_device_name") val deviceName: String? = null,
    @SerializedName("status") val status: String? = null,
)

/** Also the body of a 400. */
data class AdGuardDdnsAnswerDto(@SerializedName("status") val status: String? = null)
