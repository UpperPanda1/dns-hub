package org.rafee_m.dnshub.data.adguard.settings

import org.rafee_m.dnshub.data.adguard.api.AdGuardBlockingModeDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardEnabledIdDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardScheduleDayDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardScheduleDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardSchedulePeriodDto
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.domain.adguard.AdGuardAnswerInput
import org.rafee_m.dnshub.domain.adguard.AdGuardBlockingAnswer
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday

// One read of an AdGuard server's settings, every value kept (plan 2026-12-18-adguard-settings-snapshot-and-list-
// writes, Task 1). The DTO is read here and nowhere else in the settings code; pages, the registry and the list
// writes read this snapshot. `null` always means "the app doesn't know": AdGuard sent nothing, or sent something the
// app can't use whole. The parental pause schedule is read since Slice 8.7 (plan 2026-12-19-adguard-parental, Task 3).

/**
 * The settings of one AdGuard DNS server as one read returned them, nested like `/oapi/v1/dns_servers/{id}/settings`.
 * A section AdGuard didn't send is `null`, and so is every value AdGuard left out of a section it did send.
 */
data class AdGuardServerSettingsSnapshot(
    val protectionEnabled: Boolean? = null,
    val safebrowsing: Safebrowsing? = null,
    val filterLists: FilterLists? = null,
    val userRules: UserRules? = null,
    val parental: Parental? = null,
    val access: Access? = null,
    val blockingMode: AdGuardBlockingMode? = null,
    val blockTtlSeconds: Int? = null,
    val blockChromePrefetch: Boolean? = null,
    val blockFirefoxCanary: Boolean? = null,
    val blockPrivateRelay: Boolean? = null,
    val ipLogEnabled: Boolean? = null,
    val autoConnectDevicesEnabled: Boolean? = null,
) {
    data class Safebrowsing(
        val enabled: Boolean? = null,
        val blockDangerousDomains: Boolean? = null,
        val blockNewlyRegisteredDomains: Boolean? = null,
        val typosquatting: Boolean? = null,
        val homoglyph: Boolean? = null,
        val blockingMode: AdGuardBlockingMode? = null,
    )

    /** The server's blocklists: `lists` in AdGuard's order, built-in and the account's own lists alike. */
    data class FilterLists(val enabled: Boolean? = null, val lists: List<AdGuardListEntry>? = null)

    /** The user's own rules, exactly as stored (AdGuard keeps order, blanks and duplicates; live 2026-12-18). */
    data class UserRules(val enabled: Boolean? = null, val rules: List<String>? = null, val rulesCount: Int? = null)

    /**
     * Parental control. `blockedServices` is AdGuard's whole service catalog, each with its own on/off. `schedule` is
     * the pause schedule (only days with pauses, each once); `null` when the app can't send it back whole.
     * `blockedCategories` is every website category with its on/off; only [settingsWithCategories] reads it.
     */
    data class Parental(
        val enabled: Boolean? = null,
        val blockAdultWebsites: Boolean? = null,
        val safeSearch: Boolean? = null,
        val youtubeRestricted: Boolean? = null,
        val blockedServices: List<AdGuardListEntry>? = null,
        val schedule: List<AdGuardScheduleDay>? = null,
        val blockedCategories: List<AdGuardListEntry>? = null,
    )

    /** Access: clients (IP, CIDR or ASN) allowed or blocked, and domains the server refuses to answer. */
    data class Access(
        val enabled: Boolean? = null,
        val allowedClients: List<String>? = null,
        val blockedClients: List<String>? = null,
        val blockedDomainRules: List<String>? = null,
        val blockKnownScanners: Boolean? = null,
    )
}

/** How blocked domains are answered. `mode` is kept as AdGuard's text, so a mode the app doesn't know survives. */
data class AdGuardBlockingMode(val mode: String? = null, val ipv4: String? = null, val ipv6: String? = null) {
    /** The answer the app has words for; `null` for one it doesn't know. */
    val answer: AdGuardBlockingAnswer? get() = AdGuardBlockingAnswer.entries.firstOrNull { it.apiValue == mode }
}

/** What the dialog checked, as AdGuard stores it. */
fun AdGuardAnswerInput.Valid.toBlockingMode() = AdGuardBlockingMode(answer.apiValue, ipv4, ipv6)

private val AdGuardBlockingAnswer.apiValue: String
    get() = when (this) {
        AdGuardBlockingAnswer.ZeroIp -> "NULL_IP"
        AdGuardBlockingAnswer.Refused -> "REFUSED"
        AdGuardBlockingAnswer.NxDomain -> "NXDOMAIN"
        AdGuardBlockingAnswer.CustomIp -> "CUSTOM_IP"
    }

/**
 * One entry of a list whose entries are switched on and off: a blocklist (`filter_id`) or a blocked service (`id`).
 * The spec gives these entries no other field (v1.17.4), so an entry read here can be sent back whole.
 */
data class AdGuardListEntry(val id: String, val enabled: Boolean)

/**
 * Whether this server certainly filters nothing, though its protection may be on: Blocklists, Security, Parental control and User rules
 * are each off, or on with nothing in them [live 2026-12-26: a blocked site opens, and AdGuard goes on saying `protection_enabled: true`].
 *
 * Anything AdGuard left out counts as filtering, for the answer takes a promise away and must be right. Parental control counts as
 * filtering whenever it is on: it also blocks categories, which the official answer doesn't show. (Access refuses, it doesn't filter.)
 *
 * The account's own lists are the exception: they can be on and do nothing, so what [customLists] says counts and not the switch.
 *
 * @return `null` when own lists are all that is on, none is known to work and at least one isn't known: then neither "protected" nor
 *   "filters nothing" may be said.
 */
fun AdGuardServerSettingsSnapshot.filtersNothing(customLists: Map<String, AdGuardCustomListState> = emptyMap()): Boolean? {
    val lists = filterLists ?: return false
    val security = safebrowsing ?: return false
    val rules = userRules ?: return false
    val othersOff = (security.enabled == false || security.protections.all { it == false }) &&
        // The list of servers leaves the rules out (`rules: []`), but not how many there are.
        (rules.enabled == false || rules.rulesCount == 0) &&
        parental?.enabled == false
    if (!othersOff) return false
    if (lists.enabled == false) return true
    val filtering = lists.lists?.filter { it.enabled }?.map { if (isCustomBlocklist(it.id)) customLists[it.id]?.filters else true }
    return when {
        filtering == null || true in filtering -> false
        null in filtering -> null
        else -> true
    }
}

/** Whether one of the account's own lists is switched on here, whatever it does. */
internal val AdGuardServerSettingsSnapshot.hasCustomListOn: Boolean
    get() = filterLists?.lists?.any { it.enabled && isCustomBlocklist(it.id) } == true

private val AdGuardServerSettingsSnapshot.Safebrowsing.protections
    get() = listOf(blockDangerousDomains, blockNewlyRegisteredDomains, typosquatting, homoglyph)

/** The server's Access settings; `null` when AdGuard left out one of the lists. A switch that isn't known counts as on. */
fun AdGuardServerSettingsSnapshot.accessState(): AdGuardAccessState? = access?.let {
    AdGuardAccessState(
        enabled = it.enabled ?: true,
        allowed = it.allowedClients ?: return null,
        disallowed = it.blockedClients ?: return null,
        domains = it.blockedDomainRules ?: return null,
    )
}

/**
 * What this server refuses; `null` when AdGuard left out any part of it. A switch that isn't known counts as on.
 *
 * @param seesCategories whether these settings were read with the categories (e-mail and password). An API key never sees them: what can't
 *   be known isn't asked about each time, while a read that failed is.
 */
fun AdGuardServerSettingsSnapshot.gate(seesCategories: Boolean): AdGuardServerGate? {
    return AdGuardServerGate(
        access = accessState() ?: return null,
        rulesOn = userRules?.enabled ?: true,
        rules = userRules?.rules ?: return null,
        parentalOn = parental?.enabled ?: true,
        softwareBlocked = if (seesCategories) {
            parental?.blockedCategories?.firstOrNull { it.id == AdGuardParentalCategory.Software.apiValue }?.enabled
        } else {
            false
        },
        customListOn = hasCustomListOn,
    )
}

internal fun AdGuardDnsServerSettingsDto.toSnapshot(): AdGuardServerSettingsSnapshot = AdGuardServerSettingsSnapshot(
    protectionEnabled = protectionEnabled,
    safebrowsing = safebrowsing?.let {
        AdGuardServerSettingsSnapshot.Safebrowsing(
            enabled = it.enabled,
            blockDangerousDomains = it.blockDangerousDomains,
            blockNewlyRegisteredDomains = it.blockNewlyRegisteredDomains,
            typosquatting = it.typosquatting,
            homoglyph = it.homoglyph,
            blockingMode = it.blockingMode?.toBlockingMode(),
        )
    },
    filterLists = filterLists?.let {
        AdGuardServerSettingsSnapshot.FilterLists(
            enabled = it.enabled,
            lists = it.filterList.wholeEntries { e -> e.filterId },
        )
    },
    userRules = userRules?.let {
        AdGuardServerSettingsSnapshot.UserRules(
            enabled = it.enabled,
            rules = it.rules.wholeStrings(),
            rulesCount = it.rulesCount,
        )
    },
    parental = parental?.let {
        AdGuardServerSettingsSnapshot.Parental(
            enabled = it.enabled,
            blockAdultWebsites = it.blockAdultWebsites,
            safeSearch = it.safeSearch,
            youtubeRestricted = it.youtubeRestricted,
            blockedServices = it.blockedServices.wholeEntries { e -> e.id },
            schedule = it.schedule?.toSchedule(),
        )
    },
    access = access?.let {
        AdGuardServerSettingsSnapshot.Access(
            enabled = it.enabled,
            allowedClients = it.allowedClients.wholeStrings(),
            blockedClients = it.blockedClients.wholeStrings(),
            blockedDomainRules = it.blockedDomainRules.wholeStrings(),
            blockKnownScanners = it.blockKnownScanners,
        )
    },
    blockingMode = blockingMode?.toBlockingMode(),
    blockTtlSeconds = blockTtlSeconds,
    blockChromePrefetch = blockChromePrefetch,
    blockFirefoxCanary = blockFirefoxCanary,
    blockPrivateRelay = blockPrivateRelay,
    ipLogEnabled = ipLogEnabled,
    autoConnectDevicesEnabled = autoConnectDevicesEnabled,
)

/**
 * The pause schedule, or `null` (unknown) when any day can't be sent back exactly as AdGuard stores it: AdGuard
 * replaces the whole schedule on every write (live 2026-12-19), so a day the app dropped or changed here would be
 * deleted or changed on the account. Unknown: no `daily_schedule`; a null day; an unknown or missing `day_of_week`; a
 * day sent twice; a day without `periods`; a day an old client switched off (`enabled: false`, its periods hidden);
 * any period with a missing or out-of-range time. A day with no periods is left out (AdGuard drops it anyway).
 * Days come Monday first and each day's pauses by start time, the order the app sends them in: the order carries no
 * meaning, and a write's re-read is compared with what was sent (Slice 8.7 review, finding 1).
 */
internal fun AdGuardScheduleDto.toSchedule(): List<AdGuardScheduleDay>? {
    // Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9): read through the nullable view.
    val days: List<AdGuardScheduleDayDto?> = days ?: return null
    val seen = mutableSetOf<AdGuardWeekday>()
    val schedule = mutableListOf<AdGuardScheduleDay>()
    for (dto in days) {
        if (dto == null || dto.legacyEnabled == false) return null
        val day = AdGuardWeekday.entries.firstOrNull { it.name == dto.dayOfWeek } ?: return null
        if (!seen.add(day)) return null
        val periods: List<AdGuardSchedulePeriodDto?> = dto.periods ?: return null
        val pauses = periods.map { it?.toPause() ?: return null }
        if (pauses.isNotEmpty()) schedule += AdGuardScheduleDay(day, pauses.sortedBy { it.start })
    }
    return schedule.sortedBy { it.day }
}

private fun AdGuardSchedulePeriodDto.toPause(): AdGuardPause? {
    val start = start?.let { t -> AdGuardTimeOfDay.of(t.hours ?: return null, t.minutes ?: return null) } ?: return null
    val end = end?.let { t -> AdGuardTimeOfDay.of(t.hours ?: return null, t.minutes ?: return null) } ?: return null
    return AdGuardPause(start, end)
}

private fun AdGuardBlockingModeDto.toBlockingMode() = AdGuardBlockingMode(mode = mode, ipv4 = ipv4, ipv6 = ipv6)

// Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9), so these take the nullable view. A
// list with any entry the app can't read is unknown (null), never the shorter list: the list writes send what was read
// back to AdGuard, which replaces the stored list with it, so a dropped entry would be deleted from the account.

private fun List<String?>?.wholeStrings(): List<String>? =
    this?.takeIf { list -> list.none { it == null } }?.filterNotNull()

internal inline fun List<AdGuardEnabledIdDto?>?.wholeEntries(
    id: (AdGuardEnabledIdDto) -> String?,
): List<AdGuardListEntry>? {
    if (this == null) return null
    return map { dto ->
        val entryId = dto?.let(id)
        val enabled = dto?.enabled
        if (entryId == null || enabled == null) return null
        AdGuardListEntry(entryId, enabled)
    }
}
