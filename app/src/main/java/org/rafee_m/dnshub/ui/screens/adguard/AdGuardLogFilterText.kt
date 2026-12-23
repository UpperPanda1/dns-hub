package org.rafee_m.dnshub.ui.screens.adguard

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogAutoRefresh

// What the filters are called, for the chips above the list and the rows in the sheet (plan 2026-12-23-adguard-log-filters,
// Task 4). One text per kind of filter, so a filter reads the same in both places.

/** The kinds of filter in the sheet, in its order; also the sheet's pages. */
internal enum class AdGuardLogFilterKind { Period, Servers, Devices, Countries, Contents, Companies, Categories }

@StringRes
internal fun AdGuardLogFilterKind.title(): Int = when (this) {
    AdGuardLogFilterKind.Period -> R.string.adguard_logs_period
    AdGuardLogFilterKind.Servers -> R.string.adguard_logs_dns_server
    AdGuardLogFilterKind.Devices -> R.string.device
    AdGuardLogFilterKind.Countries -> R.string.country
    AdGuardLogFilterKind.Contents -> R.string.adguard_logs_request_type
    AdGuardLogFilterKind.Companies -> R.string.adguard_logs_company
    AdGuardLogFilterKind.Categories -> R.string.adguard_logs_category
}

/** What it says while nothing is chosen. */
@StringRes
internal fun AdGuardLogFilterKind.allLabel(): Int = when (this) {
    AdGuardLogFilterKind.Period -> R.string.adguard_logs_period_any
    AdGuardLogFilterKind.Servers -> R.string.adguard_logs_all_servers
    AdGuardLogFilterKind.Devices -> R.string.all_devices
    AdGuardLogFilterKind.Countries -> R.string.adguard_logs_all_countries
    AdGuardLogFilterKind.Contents -> R.string.adguard_logs_all_types
    AdGuardLogFilterKind.Companies -> R.string.adguard_logs_all_companies
    AdGuardLogFilterKind.Categories -> R.string.adguard_logs_all_categories
}

/** What is chosen of this kind, short: "Pixel 9 +2"; `null` while it doesn't narrow the list. */
@Composable
internal fun AdGuardLogFilter.chosenText(kind: AdGuardLogFilterKind): String? = when (kind) {
    AdGuardLogFilterKind.Period -> period?.let { periodText(it) }
    AdGuardLogFilterKind.Servers -> when (val servers = servers) {
        AdGuardLogServers.Current -> null
        AdGuardLogServers.All -> stringResource(R.string.adguard_logs_all_servers)
        is AdGuardLogServers.Some -> firstAndMore(servers.names.values.toList())
    }
    AdGuardLogFilterKind.Devices -> firstAndMore(devices.values.toList())
    AdGuardLogFilterKind.Countries -> firstAndMore(countries.map { logCountry(it) })
    AdGuardLogFilterKind.Contents -> firstAndMore(contents.map { stringResource(it.label()) })
    AdGuardLogFilterKind.Companies -> firstAndMore(companies.values.toList())
    AdGuardLogFilterKind.Categories -> firstAndMore(categories.map { stringResource(it.label()) })
}

/** The filter without this kind: a chip's ✕. */
internal fun AdGuardLogFilter.without(kind: AdGuardLogFilterKind): AdGuardLogFilter = when (kind) {
    AdGuardLogFilterKind.Period -> copy(period = null)
    AdGuardLogFilterKind.Servers -> withServers(AdGuardLogServers.Current)
    AdGuardLogFilterKind.Devices -> copy(devices = emptyMap())
    AdGuardLogFilterKind.Countries -> copy(countries = emptySet())
    AdGuardLogFilterKind.Contents -> copy(contents = emptySet())
    AdGuardLogFilterKind.Companies -> copy(companies = emptyMap())
    AdGuardLogFilterKind.Categories -> copy(categories = emptySet())
}

@Composable
private fun firstAndMore(names: List<String>): String? = when (names.size) {
    0 -> null
    1 -> names.single()
    else -> stringResource(R.string.adguard_logs_and_more, names.first(), names.size - 1)
}

@Composable
internal fun periodText(period: AdGuardLogPeriod): String = when (period) {
    is AdGuardLogPeriod.Last -> rangeText(period.range)
    is AdGuardLogPeriod.Between -> {
        val locale = LocalConfiguration.current.locales[0]
        val from = period.fromMillis?.let { shortDateTime(it, locale) }
        val to = period.toMillis?.let { shortDateTime(it, locale) }
        when {
            from != null && to != null -> stringResource(R.string.adguard_logs_between, from, to)
            from != null -> stringResource(R.string.adguard_logs_from, from)
            to != null -> stringResource(R.string.adguard_logs_until, to)
            else -> stringResource(R.string.adguard_logs_period_any)
        }
    }
}

/** "15 min", "6 hours", "7 days", as on the website. */
@Composable
internal fun rangeText(range: AdGuardLogRange): String {
    val minutes = (range.millis / 60_000).toInt()
    return when {
        minutes < 60 -> pluralStringResource(R.plurals.adguard_logs_minutes, minutes, minutes)
        // The website says "24 hours", then "2 days".
        minutes < 48 * 60 -> (minutes / 60).let { pluralStringResource(R.plurals.adguard_logs_hours, it, it) }
        else -> (minutes / (24 * 60)).let { pluralStringResource(R.plurals.adguard_logs_days, it, it) }
    }
}

@Composable
internal fun autoRefreshText(interval: AdGuardLogAutoRefresh): String {
    val seconds = (interval.millis / 1_000).toInt()
    if (seconds < 60) return stringResource(R.string.adguard_logs_seconds, seconds)
    return (seconds / 60).let { pluralStringResource(R.plurals.adguard_logs_minutes, it, it) }
}

/** Date and time to the minute, in the app's language and the phone's time zone. */
internal fun shortDateTime(millis: Long, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

@StringRes
internal fun AdGuardParentalCategory.label(): Int = when (this) {
    AdGuardParentalCategory.Adult -> R.string.adguard_category_adult
    AdGuardParentalCategory.Drugs -> R.string.adguard_category_drugs
    AdGuardParentalCategory.Anonymizers -> R.string.adguard_category_anonymizers
    AdGuardParentalCategory.Audio -> R.string.adguard_category_audio
    AdGuardParentalCategory.Banking -> R.string.adguard_category_banking
    AdGuardParentalCategory.Blogs -> R.string.adguard_category_blogs
    AdGuardParentalCategory.Forums -> R.string.adguard_category_forums
    AdGuardParentalCategory.Communication -> R.string.adguard_category_communication
    AdGuardParentalCategory.Dating -> R.string.adguard_category_dating
    AdGuardParentalCategory.Email -> R.string.adguard_category_email
    AdGuardParentalCategory.Finance -> R.string.adguard_category_finance
    AdGuardParentalCategory.Gambling -> R.string.adguard_category_gambling
    AdGuardParentalCategory.Games -> R.string.adguard_category_games
    AdGuardParentalCategory.Jobs -> R.string.adguard_category_jobs
    AdGuardParentalCategory.News -> R.string.adguard_category_news
    AdGuardParentalCategory.Profanity -> R.string.adguard_category_profanity
    AdGuardParentalCategory.Stores -> R.string.adguard_category_stores
    AdGuardParentalCategory.Payment -> R.string.adguard_category_payment
    AdGuardParentalCategory.Religion -> R.string.adguard_category_religion
    AdGuardParentalCategory.Search -> R.string.adguard_category_search
    AdGuardParentalCategory.Social -> R.string.adguard_category_social
    AdGuardParentalCategory.Software -> R.string.adguard_category_software
    AdGuardParentalCategory.Video -> R.string.adguard_category_video
    AdGuardParentalCategory.Violence -> R.string.adguard_category_violence
    AdGuardParentalCategory.Weapons -> R.string.adguard_category_weapons
}
