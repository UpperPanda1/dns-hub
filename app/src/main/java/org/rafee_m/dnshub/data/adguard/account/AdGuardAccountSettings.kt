package org.rafee_m.dnshub.data.adguard.account

import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebAccountSettingsDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebTimezoneDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.adGuardRetention

// The settings of the whole account, which only the website's own calls have (plan 2026-12-30-adguard-account-settings): password sign-ins only.

/** @param label as AdGuard writes it, "(UTC+06:00) Asia/Dhaka"; the offset is today's. */
data class AdGuardTimezone(val id: String, val label: String)

/**
 * Everything is `null` while AdGuard didn't say.
 *
 * @param protected the protection switch of the whole account.
 * @param timezone cuts the days of the statistics, and is the clock of Parental control's pause schedule (live 2026-12-30).
 * @param reports statistics by e-mail.
 */
data class AdGuardAccountSettings(
    val protected: Boolean?,
    val keeping: AdGuardKeeping,
    val timezone: AdGuardTimezone?,
    val reports: Boolean?,
)

suspend fun AdGuardWebApi.accountSettings(): ApiResult<AdGuardAccountSettings> =
    when (val result = adGuardApiCall { getAccountSettings().toAdGuardResult() }) {
        is ApiResult.Success -> ApiResult.Success(result.value.toSettings(), result.status)
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** Only what Logs and Stats have to know about them. */
suspend fun AdGuardWebApi.keeping(): ApiResult<AdGuardKeeping> = when (val result = accountSettings()) {
    is ApiResult.Success -> ApiResult.Success(result.value.keeping, result.status)
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}

private fun AdGuardWebAccountSettingsDto.toSettings() = AdGuardAccountSettings(
    protected = protectionEnabled,
    keeping = AdGuardKeeping(queryLog?.enabled, adGuardRetention(queryLog?.retention), adGuardRetention(statistics?.retention)),
    timezone = timezone?.toTimezone(),
    reports = reports,
)

/** `null` without an id: nothing could be done with it. */
internal fun AdGuardWebTimezoneDto.toTimezone(): AdGuardTimezone? =
    id?.takeIf(String::isNotBlank)?.let { AdGuardTimezone(it, label?.takeIf(String::isNotBlank) ?: it) }
