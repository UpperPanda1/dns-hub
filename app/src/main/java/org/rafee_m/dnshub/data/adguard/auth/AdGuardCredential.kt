package org.rafee_m.dnshub.data.adguard.auth

/**
 * What DNS Hub keeps to talk to AdGuard DNS for one account: an API key the user pasted, or the OAuth token pair
 * from a password sign-in (docs/API.md §3.2). The password itself is never part of it (CLAUDE.md §11).
 *
 * Both override `toString()` so a credential that ends up in a log line, an exception message or a crash report
 * shows `****` instead of the secret.
 */
sealed interface AdGuardCredential {

    data class ApiKey(val key: String) : AdGuardCredential {
        override fun toString(): String = "ApiKey(****)"
    }

    /**
     * @param expiresAtMillis when the access token stops working, from `expires_in` (advisory: AdGuard can end it
     *   earlier, e.g. when the same login refreshes elsewhere).
     */
    data class OAuth(
        val accessToken: String,
        val refreshToken: String,
        val expiresAtMillis: Long,
    ) : AdGuardCredential {
        override fun toString(): String = "OAuth(****, expiresAtMillis=$expiresAtMillis)"
    }
}

/** How a password sign-in attempt ended; each case has its own message on the sign-in screen. */
sealed interface AdGuardSignInOutcome {
    data class Success(val credential: AdGuardCredential.OAuth) : AdGuardSignInOutcome

    /** 2FA is on: ask for the 6-digit code and send the same request again with it. */
    data object TwoFactorRequired : AdGuardSignInOutcome

    data object InvalidCredentials : AdGuardSignInOutcome
    data object InvalidCode : AdGuardSignInOutcome
    data object TooManyAttempts : AdGuardSignInOutcome
    data object Offline : AdGuardSignInOutcome
    data object Unknown : AdGuardSignInOutcome
}

/** How a token refresh ended. */
sealed interface AdGuardRefreshResult {
    data class Refreshed(val credential: AdGuardCredential.OAuth) : AdGuardRefreshResult

    /** AdGuard refused the refresh token: the account must sign in again. */
    data object Rejected : AdGuardRefreshResult

    /** Offline or a server error: try again later; the account stays signed in. */
    data object Failed : AdGuardRefreshResult
}
