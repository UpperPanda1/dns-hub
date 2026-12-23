package org.rafee_m.dnshub.domain.adguard

import java.net.IDN
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

// What the Logs tab can be narrowed to (plan 2026-12-23-adguard-log-filters, Task 1). Everything the website's Query log
// offers, read from its code and measured on both logs [live 2026-12-23] (docs/API.md §3.3 "Query log, filters").
//
// Two types on purpose: [AdGuardLogFilter] is what the user **chose** ("the last 7 days"), [AdGuardLogQuery] what is
// **asked** (from this millisecond on). The second is made once per list, so all its pages mean the same period.

/** The website's twelve period shortcuts, in its order. */
enum class AdGuardLogRange(val millis: Long) {
    Minute1(60_000L),
    Minutes5(5 * 60_000L),
    Minutes15(15 * 60_000L),
    Minutes30(30 * 60_000L),
    Hour1(3_600_000L),
    Hours6(6 * 3_600_000L),
    Hours12(12 * 3_600_000L),
    Hours24(24 * 3_600_000L),
    Days2(2 * 86_400_000L),
    Days7(7 * 86_400_000L),
    Days30(30 * 86_400_000L),
    Days90(90 * 86_400_000L),
}

/** Which time the log shows; `null` in the filter means any time. */
sealed interface AdGuardLogPeriod {
    /** Up to now, counted back from each time the newest page is read. */
    data class Last(val range: AdGuardLogRange) : AdGuardLogPeriod

    /** Fixed ends, both inclusive; `null` leaves that side open. */
    data class Between(val fromMillis: Long?, val toMillis: Long?) : AdGuardLogPeriod
}

/** Whose requests: the tab starts with the server being configured (F1). */
sealed interface AdGuardLogServers {
    data object Current : AdGuardLogServers
    data object All : AdGuardLogServers

    /** @param names the chosen servers' ids with their names, so the filter can be shown without another request. */
    data class Some(val names: Map<String, String>) : AdGuardLogServers
}

/** The ids that are ticked: none for all servers. [currentServer] is the one being configured. */
fun AdGuardLogServers.chosenIds(currentServer: String): Set<String> = when (this) {
    AdGuardLogServers.Current -> setOf(currentServer)
    AdGuardLogServers.All -> emptySet()
    is AdGuardLogServers.Some -> names.keys
}

/**
 * After a tap on the server [id]: added, or taken away. Taking the last one away means all servers, because "no server"
 * is no question; only the one being configured is the tab's normal state again.
 *
 * @param names the names of the servers on the page.
 */
fun AdGuardLogServers.toggled(id: String, currentServer: String, names: Map<String, String>): AdGuardLogServers {
    val before = chosenIds(currentServer)
    val ids = if (id in before) before - id else before + id
    return when (ids) {
        emptySet<String>() -> AdGuardLogServers.All
        setOf(currentServer) -> AdGuardLogServers.Current
        else -> AdGuardLogServers.Some(ids.associateWith { names[it] ?: it })
    }
}

/** AdGuard's 25 parental categories in the website's order, which is alphabetical in English. */
enum class AdGuardParentalCategory(val apiValue: String) {
    Adult("adult"),
    Drugs("drugs"),
    Anonymizers("anon"),
    Audio("audio"),
    Banking("bank"),
    Blogs("blog"),
    Forums("forum"),
    Communication("comm"),
    Dating("dating"),
    Email("email"),
    Finance("finance"),
    Gambling("gambling"),
    Games("games"),
    Jobs("job"),
    News("news"),
    Profanity("profanity"),
    Stores("store"),
    Payment("payment"),
    Religion("religion"),
    Search("search"),
    Social("social"),
    Software("software"),
    Video("video"),
    Violence("violence"),
    Weapons("weapons"),
    ;

    companion object {
        /** `null` for a category AdGuard adds later. */
        fun fromApi(value: String?): AdGuardParentalCategory? = entries.firstOrNull { it.apiValue == value }
    }
}

/**
 * What the user chose. An empty set means "all" of that kind.
 *
 * @param devices [companies] ids with the names to show; a company without a name must never get here: AdGuard ignores
 *   its id and returns every request (measured on both logs).
 * @param countries AdGuard's codes, `QN` (no destination) and `UNKNOWN_COUNTRY` included.
 */
data class AdGuardLogFilter(
    val status: AdGuardLogResult? = null,
    val search: String = "",
    val period: AdGuardLogPeriod? = null,
    val servers: AdGuardLogServers = AdGuardLogServers.Current,
    val devices: Map<String, String> = emptyMap(),
    val countries: Set<String> = emptySet(),
    val contents: Set<AdGuardLogContent> = emptySet(),
    val companies: Map<String, String> = emptyMap(),
    val categories: Set<AdGuardParentalCategory> = emptySet(),
) {
    /** How many kinds of filter are set in the Filters sheet (status and search show themselves). */
    val count: Int
        get() = listOf(
            period != null, servers != AdGuardLogServers.Current, devices.isNotEmpty(), countries.isNotEmpty(),
            contents.isNotEmpty(), companies.isNotEmpty(), categories.isNotEmpty(),
        ).count { it }

    /** Anything at all narrows the list, so an empty one doesn't mean an empty log. */
    val isSet: Boolean get() = count > 0 || status != null || search.isNotBlank()

    /**
     * Only the website's log knows these. The official one **ignores** a parental category and answers with every
     * request, so such a filter must never be sent there (F7).
     */
    val needsWebsite: Boolean get() = companies.isNotEmpty() || categories.isNotEmpty()

    /** Other servers have other devices, so a device chosen before would silently find nothing. */
    fun withServers(servers: AdGuardLogServers): AdGuardLogFilter =
        if (servers == this.servers) this else copy(servers = servers, devices = emptyMap())

    /** What stays for another account or server (F5): ids of the previous one would find nothing. */
    fun forAnotherServer(): AdGuardLogFilter = AdGuardLogFilter(status = status)

    /** Where the user searched is personal data, as in [AdGuardLogEntry]. */
    override fun toString(): String = "AdGuardLogFilter(status=$status, count=$count)"
}

/**
 * What is asked, the same for every page of one list.
 *
 * @param serverIds empty for all servers.
 * @param nowMillis when the list was started: the end of an open period for the official log, which needs both ends.
 */
data class AdGuardLogQuery(
    val status: AdGuardLogResult?,
    val search: String?,
    val fromMillis: Long?,
    val toMillis: Long?,
    val nowMillis: Long,
    val serverIds: List<String>,
    val deviceIds: List<String>,
    val countries: List<String>,
    val contents: List<String>,
    val companyIds: List<String>,
    val categories: List<String>,
) {
    /** With a fixed end nothing new can appear, and AdGuard gives no cursor to ask with. */
    val canGrow: Boolean get() = toMillis == null

    /** Only the website's log can answer this ([AdGuardLogFilter.needsWebsite]). */
    val needsWebsite: Boolean get() = companyIds.isNotEmpty() || categories.isNotEmpty()

    override fun toString(): String = "AdGuardLogQuery(status=$status)"
}

/** The filter as a question about [currentServer]'s log, asked at [nowMillis]. */
fun AdGuardLogFilter.query(currentServer: String, nowMillis: Long): AdGuardLogQuery {
    val (from, to) = when (period) {
        null -> null to null
        is AdGuardLogPeriod.Last -> (nowMillis - period.range.millis) to null
        is AdGuardLogPeriod.Between -> period.ordered()
    }
    return AdGuardLogQuery(
        status = status,
        search = adGuardLogSearch(search),
        fromMillis = from,
        toMillis = to,
        nowMillis = nowMillis,
        serverIds = when (servers) {
            AdGuardLogServers.Current -> listOf(currentServer)
            AdGuardLogServers.All -> emptyList()
            is AdGuardLogServers.Some -> servers.names.keys.toList()
        },
        deviceIds = devices.keys.toList(),
        countries = countries.toList(),
        contents = contents.map { it.apiValue },
        companyIds = companies.keys.toList(),
        categories = categories.map { it.apiValue },
    )
}

/** Start after end is swapped, as the website does: AdGuard would refuse it, or find nothing. */
private fun AdGuardLogPeriod.Between.ordered(): Pair<Long?, Long?> =
    if (fromMillis != null && toMillis != null && fromMillis > toMillis) toMillis to fromMillis else fromMillis to toMillis

/**
 * The text to search for, `null` for none. The log stores international names in Unicode and finds nothing for their
 * `xn--` form [live 2026-12-23], which is the form "Copy domain" gives: so a pasted one is turned back.
 */
fun adGuardLogSearch(typed: String): String? {
    val text = typed.trim()
    if (text.isEmpty()) return null
    // toUnicode never throws; a part it can't read stays as it is.
    return if ("xn--" in text.lowercase()) IDN.toUnicode(text) else text
}

/**
 * A chosen day and time as one end of a period. The pickers know minutes, so an end includes its whole minute: "until
 * 14:30" has the request of 14:30:20.
 */
fun adGuardLogPeriodEnd(date: LocalDate, time: LocalTime, zone: ZoneId, isEnd: Boolean): Long {
    val start = date.atTime(time.hour, time.minute).atZone(zone).toInstant().toEpochMilli()
    return if (isEnd) start + 59_999 else start
}
