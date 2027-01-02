package org.rafee_m.dnshub.data.adguard.account

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebAccountSettingsDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebTimezoneDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.adGuardRetention

// The settings of the whole account, which only the website's own calls have (plan 2026-12-30-adguard-account-settings): password sign-ins only.

/** @param label as AdGuard writes it, "(UTC+06:00) Asia/Dhaka"; the offset is today's. */
data class AdGuardTimezone(val id: String, val label: String)

/** Those with every word of [query] in their label, whichever way they are typed: "new york" finds America/New_York. */
fun List<AdGuardTimezone>.matching(query: String): List<AdGuardTimezone> {
    val words = query.replace('_', ' ').split(' ').filter(String::isNotEmpty)
    return filter { zone -> zone.label.replace('_', ' ').let { label -> words.all { label.contains(it, ignoreCase = true) } } }
}

/**
 * Everything is `null` while AdGuard didn't say.
 *
 * @param protected the protection switch of the whole account.
 * @param timezone cuts the days of the statistics, and is the clock of Parental control's pause schedule (live 2026-12-30).
 * @param reports statistics by e-mail.
 * @param requestsPerSecond the raised rate limit of a Team or Enterprise plan; `null` is AdGuard's default, whose number it doesn't say.
 */
data class AdGuardAccountSettings(
    val protected: Boolean?,
    val keeping: AdGuardKeeping,
    val timezone: AdGuardTimezone?,
    val reports: Boolean?,
    val requestsPerSecond: Long? = null,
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

/**
 * One change of these settings. One at a time, each with a value: AdGuard answers 200 to a change it doesn't understand, or without a value, and does
 * nothing (live 2026-12-30). So a field is never left out by accident, and [isIn] a fresh read says whether it happened.
 */
sealed interface AdGuardAccountChange {
    data class Protection(val on: Boolean) : AdGuardAccountChange

    /** Off stops the statistics as well; what is there stays. */
    data class Logging(val on: Boolean) : AdGuardAccountChange

    /** A shorter one deletes what is older, at once and for good. */
    data class LogRetention(val value: AdGuardRetention) : AdGuardAccountChange

    /** See [LogRetention]. */
    data class StatisticsRetention(val value: AdGuardRetention) : AdGuardAccountChange
    data class Timezone(val value: AdGuardTimezone) : AdGuardAccountChange
    data class Reports(val on: Boolean) : AdGuardAccountChange

    fun isIn(settings: AdGuardAccountSettings): Boolean = when (this) {
        is Protection -> settings.protected == on
        is Logging -> settings.keeping.logging == on
        is LogRetention -> settings.keeping.log == value
        is StatisticsRetention -> settings.keeping.statistics == value
        is Timezone -> settings.timezone?.id == value.id
        is Reports -> settings.reports == on
    }
}

private fun AdGuardAccountChange.toBody(): JsonObject = when (this) {
    is AdGuardAccountChange.Protection -> json("protection_enabled", JsonPrimitive(on))
    is AdGuardAccountChange.Logging -> json("query_log_settings", json("query_log_enabled", JsonPrimitive(on)))
    is AdGuardAccountChange.LogRetention -> json("query_log_settings", json("retention", JsonPrimitive(value.apiValue)))
    is AdGuardAccountChange.StatisticsRetention -> json("statistics_settings", json("retention", JsonPrimitive(value.apiValue)))
    is AdGuardAccountChange.Timezone -> json("timezone_id", JsonPrimitive(value.id))
    is AdGuardAccountChange.Reports -> json("statistics_notifications_enabled", JsonPrimitive(on))
}

private fun json(name: String, value: JsonElement) = JsonObject().apply { add(name, value) }

/** Success only means that AdGuard answered 200: read [accountSettings] afterwards. */
suspend fun AdGuardWebApi.changeAccount(change: AdGuardAccountChange): ApiResult<Unit> =
    adGuardApiCall { updateAccountSettings(change.toBody()).toAdGuardEmptyResult() }

/** The time zones to choose from, in AdGuard's order: by offset, then by name. */
suspend fun AdGuardWebApi.timezones(): ApiResult<List<AdGuardTimezone>> = when (val result = adGuardApiCall { getTimezones().toAdGuardResult() }) {
    is ApiResult.Success -> ApiResult.Success(result.value.mapNotNull { it?.toTimezone() }, result.status)
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}

private fun AdGuardWebAccountSettingsDto.toSettings() = AdGuardAccountSettings(
    protected = protectionEnabled,
    keeping = AdGuardKeeping(queryLog?.enabled, adGuardRetention(queryLog?.retention), adGuardRetention(statistics?.retention)),
    timezone = timezone?.toTimezone(),
    reports = reports,
    requestsPerSecond = rateLimit?.requestsPerSecond?.takeIf { it > 0 },
)

/** `null` without an id: nothing could be done with it. */
internal fun AdGuardWebTimezoneDto.toTimezone(): AdGuardTimezone? =
    id?.takeIf(String::isNotBlank)?.let { AdGuardTimezone(it, label?.takeIf(String::isNotBlank) ?: it) }

/** How many requests a day the account makes on average, by AdGuard's own count; a success with `null` when there is none (yet). */
suspend fun AdGuardWebApi.averageRequests(): ApiResult<Long?> = when (val result = adGuardApiCall { getAccount().toAdGuardResult() }) {
    is ApiResult.Success -> ApiResult.Success(result.value.license?.requests?.averagePerDay?.takeIf { it > 0 }, result.status)
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}
