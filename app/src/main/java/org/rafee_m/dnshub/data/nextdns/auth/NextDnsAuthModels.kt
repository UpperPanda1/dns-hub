package org.rafee_m.dnshub.data.nextdns.auth

import org.rafee_m.dnshub.domain.account.AccountId

import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile

enum class NextDnsLoginMode {
    Password,
    ApiKey,
}

enum class NextDnsLoginField {
    Email,
    Password,
    Code,
    ApiKey,
}

sealed interface NextDnsLoginFailure {
    data object Required : NextDnsLoginFailure
    data object InvalidEmail : NextDnsLoginFailure
    data object InvalidCredentials : NextDnsLoginFailure
    data object InvalidTwoFactorCode : NextDnsLoginFailure
    data object InvalidTwoFactorFormat : NextDnsLoginFailure
    data object InvalidApiKey : NextDnsLoginFailure
    data object Offline : NextDnsLoginFailure
    data object ServerUnavailable : NextDnsLoginFailure

    /** 20 accounts exist and this sign-in is none of them (checked before any network call). */
    data object AccountLimitReached : NextDnsLoginFailure

    /** The verified key couldn't be saved on the phone (encryption or disk). Retrying reuses the same key. */
    data object StorageFailed : NextDnsLoginFailure
    data object Unknown : NextDnsLoginFailure
}

data class NextDnsLoginUiState(
    val mode: NextDnsLoginMode = NextDnsLoginMode.Password,
    val email: String = "",
    val password: String = "",
    val code: String = "",
    val apiKey: String = "",
    val requiresTwoFactor: Boolean = false,
    val submitting: Boolean = false,
    val fieldErrors: Map<NextDnsLoginField, NextDnsLoginFailure> = emptyMap(),
    val generalError: NextDnsLoginFailure? = null,
)

sealed interface NextDnsLoginOutcome {
    /** The key works and is stored in [accountId]; the ViewModel never sees the key itself. */
    data class Authenticated(
        val profiles: List<NextDnsProfile>,
        val accountId: AccountId,
    ) : NextDnsLoginOutcome

    data object RequiresTwoFactor : NextDnsLoginOutcome

    data class Failure(
        val reason: NextDnsLoginFailure,
        val field: NextDnsLoginField? = null,
    ) : NextDnsLoginOutcome
}

internal fun NextDnsLoginOutcome.Failure.fieldErrors(
    mode: NextDnsLoginMode,
): Map<NextDnsLoginField, NextDnsLoginFailure> = when {
    mode == NextDnsLoginMode.Password && reason == NextDnsLoginFailure.InvalidCredentials ->
        mapOf(
            NextDnsLoginField.Email to reason,
            NextDnsLoginField.Password to reason,
        )

    field != null -> mapOf(field to reason)
    else -> emptyMap()
}

internal fun isValidTwoFactorCode(code: String): Boolean =
    code.length == 6 && code.all(Char::isDigit)
