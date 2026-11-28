package org.rafee_m.dnshub.data.adguard.auth

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import java.io.IOException

/** AG-2: every answer of the password grant maps to one sign-in outcome (docs/API.md §3.2). */
class AdGuardTokenClassifierTest {

    private val tokens = AdGuardTokenResponseDto(
        accessToken = "access",
        refreshToken = "refresh",
        expiresIn = 604_799,
        tokenType = "bearer",
    )

    private fun classify(result: ApiResult<AdGuardTokenResponseDto>, codeSent: Boolean = false) =
        classifyPasswordGrant(result, codeSent, nowMillis = 1_000L)

    @Test
    fun `200 with tokens is Success with an absolute expiry`() {
        assertEquals(
            AdGuardSignInOutcome.Success(
                AdGuardCredential.OAuth("access", "refresh", expiresAtMillis = 1_000L + 604_799_000L),
            ),
            classify(ApiResult.Success(tokens, 200)),
        )
    }

    @Test
    fun `200 without an access or refresh token is Unknown`() {
        assertEquals(AdGuardSignInOutcome.Unknown, classify(ApiResult.Success(tokens.copy(accessToken = null), 200)))
        assertEquals(AdGuardSignInOutcome.Unknown, classify(ApiResult.Success(tokens.copy(refreshToken = " "), 200)))
    }

    @Test
    fun `missing expires_in falls back to zero so the first request refreshes`() {
        assertEquals(
            AdGuardSignInOutcome.Success(AdGuardCredential.OAuth("access", "refresh", expiresAtMillis = 1_000L)),
            classify(ApiResult.Success(tokens.copy(expiresIn = null), 200)),
        )
    }

    @Test
    fun `2fa_required asks for the code`() {
        assertEquals(
            AdGuardSignInOutcome.TwoFactorRequired,
            classify(ApiResult.ServerFailure(401, listOf(ApiProblem("2fa_required")))),
        )
    }

    @Test
    fun `bad_credentials is InvalidCredentials`() {
        assertEquals(
            AdGuardSignInOutcome.InvalidCredentials,
            classify(ApiResult.ServerFailure(401, listOf(ApiProblem("bad_credentials")))),
        )
    }

    @Test
    fun `another 401 after a code was sent is InvalidCode, before that InvalidCredentials`() {
        val failure = ApiResult.ServerFailure(401, listOf(ApiProblem("something_else")))

        assertEquals(AdGuardSignInOutcome.InvalidCode, classify(failure, codeSent = true))
        assertEquals(AdGuardSignInOutcome.InvalidCredentials, classify(failure, codeSent = false))
    }

    @Test
    fun `bad_credentials stays InvalidCredentials even with a code`() {
        assertEquals(
            AdGuardSignInOutcome.InvalidCredentials,
            classify(ApiResult.ServerFailure(401, listOf(ApiProblem("bad_credentials"))), codeSent = true),
        )
    }

    @Test
    fun `offline, rate limit and other failures`() {
        assertEquals(AdGuardSignInOutcome.Offline, classify(ApiResult.NetworkFailure(IOException())))
        assertEquals(AdGuardSignInOutcome.TooManyAttempts, classify(ApiResult.ServerFailure(429, emptyList())))
        assertEquals(AdGuardSignInOutcome.Unknown, classify(ApiResult.ServerFailure(500, emptyList())))
        assertEquals(AdGuardSignInOutcome.Unknown, classify(ApiResult.ServerFailure(400, listOf(ApiProblem("BAD_REQUEST")))))
        assertEquals(AdGuardSignInOutcome.Unknown, classify(ApiResult.SerializationFailure(IllegalStateException())))
    }

    @Test
    fun `credentials never print their secrets`() {
        val oauth = AdGuardCredential.OAuth("access-secret", "refresh-secret", 1L)
        val key = AdGuardCredential.ApiKey("key-secret")

        listOf(oauth.toString(), key.toString(), AdGuardSignInOutcome.Success(oauth).toString()).forEach {
            assert(!it.contains("secret")) { it }
        }
    }

    @Test
    fun `a huge expires_in saturates instead of wrapping into the past`() {
        val oauth = AdGuardTokenResponseDto(accessToken = "a", refreshToken = "r", expiresIn = Long.MAX_VALUE)
            .toOAuth(nowMillis = 1_000L, fallbackRefreshToken = null)

        val expiresAt = requireNotNull(oauth).expiresAtMillis
        assert(expiresAt > Long.MAX_VALUE - 1_000L) { "wrapped or clamped too early: $expiresAt" }
    }
}
