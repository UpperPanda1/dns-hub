package org.rafee_m.dnshub.ui.screens.adguard

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import java.util.Locale
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames

// The words of the Logs tab, shared by its rows and its details (plan 2026-12-23-adguard-logs, Task 6).

@StringRes
internal fun AdGuardLogResult.label(): Int = when (this) {
    AdGuardLogResult.Processed -> R.string.adguard_logs_processed
    AdGuardLogResult.Blocked -> R.string.adguard_logs_blocked
    AdGuardLogResult.Unblocked -> R.string.adguard_logs_unblocked
    AdGuardLogResult.Modified -> R.string.adguard_logs_modified
}

/**
 * Who decided it: the blocklist's or service's own name when it is known, else the website's word for the kind of
 * reason. `null` when nothing decided anything (a processed request).
 */
@Composable
internal fun logReason(entry: AdGuardLogEntry, names: AdGuardLogNames): String? =
    logReason(entry.source, entry.blocklistId, entry.serviceId, entry.categoryId, names)

/** The same for an answer of "Check a domain", which is no log entry. */
@Composable
internal fun logReason(source: AdGuardLogSource?, blocklistId: String?, serviceId: String?, categoryId: String?, names: AdGuardLogNames): String? = when (source) {
    null -> null
    AdGuardLogSource.Blocklist -> names.blocklists[blocklistId] ?: stringResource(R.string.adguard_logs_source_blocklist)
    AdGuardLogSource.Service -> names.services[serviceId] ?: stringResource(R.string.adguard_logs_source_service)
    AdGuardLogSource.UserRule -> stringResource(R.string.adguard_logs_source_user_rule)
    AdGuardLogSource.Security -> stringResource(R.string.adguard_logs_source_security)
    AdGuardLogSource.SafeSearch -> stringResource(R.string.adguard_parental_safe_search)
    AdGuardLogSource.YouTube -> stringResource(R.string.adguard_parental_youtube)
    AdGuardLogSource.Adult -> stringResource(R.string.adguard_logs_source_adult)
    AdGuardLogSource.Category -> AdGuardParentalCategory.fromApi(categoryId)?.let { stringResource(it.label()) }
        ?: stringResource(R.string.adguard_logs_source_category)
    AdGuardLogSource.Schedule -> stringResource(R.string.adguard_logs_source_schedule)
    AdGuardLogSource.NewDomain -> stringResource(R.string.adguard_logs_source_new_domain)
    AdGuardLogSource.Typosquatting -> stringResource(R.string.adguard_security_typosquatting)
    AdGuardLogSource.Homoglyph -> stringResource(R.string.adguard_logs_source_homoglyph)
}

/** The device's name; its id when the name isn't known (yet), so two devices never look the same. */
internal fun logDevice(entry: AdGuardLogEntry, names: AdGuardLogNames): String? =
    entry.deviceName ?: names.devices[entry.deviceId] ?: entry.deviceId

/** The server's name: the row's own, the one being configured, or the one asked for; its id when nobody knows a name. */
internal fun logServer(entry: AdGuardLogEntry, names: AdGuardLogNames, account: Account?): String? = entry.serverName
    ?: account?.profileName?.takeIf { entry.serverId == null || entry.serverId == account.profileId }
    ?: names.servers[entry.serverId]
    ?: entry.serverId

/** The name the letter badge stands for: without `www.`, or half the list would be a "W". */
internal fun logBadgeName(domain: String): String = domain.removePrefix("www.").ifEmpty { domain }

@StringRes
internal fun AdGuardLogContent.label(): Int = when (this) {
    AdGuardLogContent.Ads -> R.string.adguard_logs_content_ads
    AdGuardLogContent.Trackers -> R.string.adguard_logs_content_trackers
    AdGuardLogContent.SocialMedia -> R.string.adguard_logs_content_social
    AdGuardLogContent.Cdn -> R.string.adguard_logs_content_cdn
    AdGuardLogContent.Other -> R.string.adguard_logs_content_other
}

/** What a DNS record type is for; `null` for one that is too rare to explain. */
@StringRes
internal fun recordTypeMeaning(type: String): Int? = when (type.uppercase(Locale.ROOT)) {
    "A" -> R.string.adguard_record_a
    "AAAA" -> R.string.adguard_record_aaaa
    "HTTPS", "SVCB" -> R.string.adguard_record_https
    "CNAME" -> R.string.adguard_record_cname
    "TXT" -> R.string.adguard_record_txt
    "PTR" -> R.string.adguard_record_ptr
    "MX" -> R.string.adguard_record_mx
    "SRV" -> R.string.adguard_record_srv
    "NS", "SOA" -> R.string.adguard_record_ns
    "DS", "DNSKEY" -> R.string.adguard_record_dnssec
    else -> null
}

/** The encrypted protocols by their names, which are the same in every language; `null` for plain DNS or an unknown one. */
internal fun securedProtocol(apiValue: String?): String? = when (apiValue) {
    "DOH" -> "DNS-over-HTTPS"
    "DOT" -> "DNS-over-TLS"
    "DOQ" -> "DNS-over-QUIC"
    "DNSCRYPT", "DNSCRYPT_TCP", "DNSCRYPT_UDP" -> "DNSCrypt"
    else -> null
}

internal fun isPlainProtocol(apiValue: String?): Boolean = apiValue in setOf("DNS", "PLAIN_TCP", "PLAIN_UDP")

/**
 * A country by its name in the app's language. AdGuard also uses codes that are no country: `QN` for "there was no
 * destination" (a blocked request), and others for "unknown", which the website words the same way.
 */
@Composable
internal fun logCountry(code: String): String {
    if (code.equals("QN", ignoreCase = true)) return stringResource(R.string.adguard_logs_no_destination)
    return countryName(code, LocalConfiguration.current.locales[0])
        ?: stringResource(R.string.adguard_logs_unknown_destination)
}

/** `null` for what is no two-letter country code, or one the phone has no name for (Java then returns the code). */
internal fun countryName(code: String, language: Locale): String? {
    if (code.length != 2 || !code.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
    return Locale.Builder().setRegion(code).build().getDisplayCountry(language)
        .takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
}
