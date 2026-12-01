package org.rafee_m.dnshub.data.adguard.auth

import com.google.gson.JsonParseException
import org.rafee_m.dnshub.data.adguard.account.AdGuardSignInAuth
import org.rafee_m.dnshub.data.adguard.api.AdGuardErrorParser
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.domain.ApiResult
import java.io.IOException

/**
 * Sign-in, token refresh and sign-out against AdGuard's official OAuth endpoint (D11, docs/API.md §3.2).
 *
 * The password passes through [signInWithPassword] once per attempt and is not kept here; the caller (the
 * sign-in ViewModel) holds it only between the password step and the 2FA step (plan R3). Storing the returned
 * credential is the caller's job (encrypted store, Slice 3).
 *
 * @param api must come from an HTTP client without the credential interceptor and the token authenticator.
 * @param clock current time in milliseconds; injected for tests.
 */
class AdGuardAuthRepository(
    private val api: AdGuardAuthApi,
    private val clock: () -> Long = System::currentTimeMillis,
) : AdGuardSignInAuth {

    /** One attempt. Call again with [code] after [AdGuardSignInOutcome.TwoFactorRequired]. */
    override suspend fun signInWithPassword(email: String, password: String, code: String?): AdGuardSignInOutcome {
        val result = adGuardApiCall { api.passwordGrant(email, password, code).toAdGuardResult() }
        return classifyPasswordGrant(result, codeSent = code != null, nowMillis = clock())
    }

    /**
     * Exchanges the refresh token for a new access token. **Blocking**: used by the OkHttp `Authenticator`, which
     * runs on an OkHttp worker thread, never on the main thread.
     */
    fun refreshBlocking(refreshToken: String): AdGuardRefreshResult = try {
        val response = api.refreshGrant(refreshToken).execute()
        when {
            response.isSuccessful ->
                response.body()?.toOAuth(clock(), fallbackRefreshToken = refreshToken)
                    ?.let(AdGuardRefreshResult::Refreshed)
                    ?: AdGuardRefreshResult.Failed
            // `invalid_grant` (seen as 401 [probe]; possibly 400): the refresh token itself is no longer accepted.
            // Any other 400 is a malformed request, not a reason to sign the user out.
            response.code() == 401 -> AdGuardRefreshResult.Rejected
            response.code() == 400 && isInvalidGrant(response.errorBody()?.string()) -> AdGuardRefreshResult.Rejected
            else -> AdGuardRefreshResult.Failed
        }
    } catch (_: IOException) {
        AdGuardRefreshResult.Failed
    } catch (_: JsonParseException) {
        AdGuardRefreshResult.Failed
    }

    private fun isInvalidGrant(body: String?): Boolean =
        AdGuardErrorParser.parse(body).any { it.code == "invalid_grant" }

    /**
     * Asks AdGuard to forget the token pair (live 2026-11-28: afterwards that pair's access and refresh tokens are
     * refused; other sign-ins of the same login keep working). The spec puts the refresh token in the **URL**:
     * never add a logging interceptor to the auth client, it would print the token. The local copy is deleted by
     * the caller whatever this returns, so a failure here never keeps the user signed in.
     */
    override suspend fun revoke(refreshToken: String): ApiResult<Unit> =
        adGuardApiCall { api.revoke(refreshToken).toAdGuardEmptyResult() }
}
