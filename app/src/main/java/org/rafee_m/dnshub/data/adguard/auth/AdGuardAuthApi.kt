package org.rafee_m.dnshub.data.adguard.auth

import com.google.gson.annotations.SerializedName
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * AdGuard's OAuth endpoints (docs/API.md §3.2). They take a form body (`application/x-www-form-urlencoded`), not
 * JSON. This interface must be built on an HTTP client **without** the credential interceptor and the token
 * authenticator: a refresh must never trigger another refresh (plan §3.3).
 */
interface AdGuardAuthApi {

    /** `grant_type=password`; `mfa_token` is left out (null) until AdGuard answers `2fa_required`. */
    @FormUrlEncoded
    @POST("oapi/v1/oauth_token")
    suspend fun passwordGrant(
        @Field("username") username: String,
        @Field("password") password: String,
        @Field("mfa_token") mfaToken: String?,
        @Field("grant_type") grantType: String = "password",
    ): Response<AdGuardTokenResponseDto>

    /**
     * A **blocking** call (`Call.execute()`), because it runs inside OkHttp's `Authenticator`, which is a plain
     * blocking callback on an OkHttp thread. `runBlocking` there is forbidden (CLAUDE.md §11).
     */
    @FormUrlEncoded
    @POST("oapi/v1/oauth_token")
    fun refreshGrant(
        @Field("refresh_token") refreshToken: String,
        @Field("grant_type") grantType: String = "refresh_token",
    ): Call<AdGuardTokenResponseDto>

    /** Sign-out: the spec puts the token in the query. AdGuard answers 200 even for unknown tokens [probe]. */
    @POST("oapi/v1/revoke_token")
    suspend fun revoke(@Query("refresh_token") refreshToken: String): Response<Unit>
}

/** `AccessTokenResponse`. `expires_in` is seconds (604,799 = 7 days [live 2026-11-28]). */
data class AdGuardTokenResponseDto(
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("refresh_token") val refreshToken: String? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null,
    @SerializedName("token_type") val tokenType: String? = null,
) {
    override fun toString(): String = "AdGuardTokenResponseDto(****, expiresIn=$expiresIn, tokenType=$tokenType)"
}
