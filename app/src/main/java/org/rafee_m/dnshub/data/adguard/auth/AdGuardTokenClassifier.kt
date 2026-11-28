package org.rafee_m.dnshub.data.adguard.auth

import org.rafee_m.dnshub.domain.ApiResult

/**
 * Turns the answer of a password sign-in into an [AdGuardSignInOutcome] (plan Slice 2). A pure function, so every
 * case is a one-line test (`AdGuardTokenClassifierTest`).
 *
 * @param codeSent whether this attempt carried a 2FA code. AdGuard documents no code for "wrong 2FA code", so a
 *   401 other than `bad_credentials` after a code was sent is read as a wrong code.
 * @param nowMillis the current time, injected so tests control it (CLAUDE.md §9 "Time").
 */
internal fun classifyPasswordGrant(
    result: ApiResult<AdGuardTokenResponseDto>,
    codeSent: Boolean,
    nowMillis: Long,
): AdGuardSignInOutcome = when (result) {
    is ApiResult.Success -> result.value.toOAuth(nowMillis, fallbackRefreshToken = null)
        ?.let(AdGuardSignInOutcome::Success)
        ?: AdGuardSignInOutcome.Unknown
    is ApiResult.ServerFailure -> {
        val codes = result.problems.map { it.code }.toSet()
        when {
            "2fa_required" in codes -> AdGuardSignInOutcome.TwoFactorRequired
            "bad_credentials" in codes -> AdGuardSignInOutcome.InvalidCredentials
            result.status == 401 && codeSent -> AdGuardSignInOutcome.InvalidCode
            result.status == 401 -> AdGuardSignInOutcome.InvalidCredentials
            result.status == 429 -> AdGuardSignInOutcome.TooManyAttempts
            else -> AdGuardSignInOutcome.Unknown
        }
    }
    is ApiResult.NetworkFailure -> AdGuardSignInOutcome.Offline
    is ApiResult.SerializationFailure -> AdGuardSignInOutcome.Unknown
}

/**
 * The token pair as the app stores it, or `null` if AdGuard's answer lacks a token. A refresh may omit the
 * refresh token (it stays the same [live 2026-11-28]); then [fallbackRefreshToken] is kept.
 */
internal fun AdGuardTokenResponseDto.toOAuth(
    nowMillis: Long,
    fallbackRefreshToken: String?,
): AdGuardCredential.OAuth? {
    val access = accessToken?.takeIf(String::isNotBlank) ?: return null
    val refresh = refreshToken?.takeIf(String::isNotBlank) ?: fallbackRefreshToken ?: return null
    // No expires_in → treat the token as already due, so the next request refreshes it instead of trusting it.
    // Saturating math: an absurd expires_in must not overflow into a time in the past.
    val seconds = (expiresIn ?: 0L).coerceIn(0L, (Long.MAX_VALUE - nowMillis) / 1_000L)
    return AdGuardCredential.OAuth(access, refresh, expiresAtMillis = nowMillis + seconds * 1_000L)
}
