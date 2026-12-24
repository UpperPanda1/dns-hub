package org.rafee_m.dnshub.domain.adguard

import kotlin.math.roundToInt

// The Stats tab of an AdGuard account: what it shows and where a tap leads (plan 2026-12-23-adguard-stats, Task 3; measured on
// both sources, docs/API.md §3.3 "Statistics, measured"). Which servers, devices and countries are counted is the same question
// as in the Logs tab, so it is kept in the same [AdGuardLogFilter]; only the period is a choice of its own, because AdGuard
// counts statistics for five fixed periods.

/** How AdGuard's filters call a destination it doesn't know; its rows and statistics say `""` (live 2026-12-23). */
const val UNKNOWN_COUNTRY = "UNKNOWN_COUNTRY"

/** The website's five periods. */
enum class AdGuardStatsSpan(val apiValue: String, val logRange: AdGuardLogRange) {
    Hour1("LAST_HOUR_1", AdGuardLogRange.Hour1),
    Hours24("LAST_HOUR_24", AdGuardLogRange.Hours24),
    Days7("LAST_DAYS_7", AdGuardLogRange.Days7),
    Days30("LAST_DAYS_30", AdGuardLogRange.Days30),
    Days90("LAST_DAYS_90", AdGuardLogRange.Days90),
    ;

    /** From here on a point is a day, before it an hour or a minute. */
    val isDaily: Boolean get() = this >= Days7

    /**
     * The moment whose date or time names the point that starts at [startMillis]. A day starts at midnight in the time zone of
     * the **AdGuard account**, which the phone doesn't know; taken from there, its date would be the day before for everyone
     * further west. The middle of the day has the right date up to twelve zones away.
     */
    fun labelMillis(startMillis: Long): Long = if (isDaily) startMillis + 12 * 3_600_000L else startMillis
}

/** What is asked. Empty lists mean all. */
data class AdGuardStatsQuery(
    val span: AdGuardStatsSpan,
    val serverIds: List<String>,
    val deviceIds: List<String>,
    val countries: List<String>,
)

/** This filter's servers, devices and countries as a question for the statistics; [currentServer] is the one being configured. */
fun AdGuardLogFilter.statsQuery(span: AdGuardStatsSpan, currentServer: String): AdGuardStatsQuery =
    // The time only matters for the log's own periods, which this question doesn't have.
    query(currentServer, nowMillis = 0).let { AdGuardStatsQuery(span, it.serverIds, it.deviceIds, it.countries) }

/** One step of the chart: the requests from [startMillis] until the next point. */
data class AdGuardStatsPoint(val startMillis: Long, val requests: Long, val blocked: Long)

data class AdGuardStatsContent(val content: AdGuardLogContent, val requests: Long)

/**
 * A company, destination or domain.
 *
 * @param id what the log can be asked with; `null` for a named company from the official API, which gives no ids.
 * @param name `null` where the app has its own words (countries) and for a company AdGuard has no name for.
 */
data class AdGuardStatsRow(val id: String?, val name: String?, val requests: Long, val blocked: Long) {
    /** Which sites were visited is personal data: never in a log line (CLAUDE.md §11). */
    override fun toString(): String = "AdGuardStatsRow(****)"
}

/** The network the requests came from, not a device: a phone has several (Wi-Fi, mobile). */
data class AdGuardStatsClient(val asn: Long, val network: String?, val country: String?, val requests: Long, val blocked: Long) {
    override fun toString(): String = "AdGuardStatsClient(****)"
}

/** Requests stopped by one blocklist or parental category. */
data class AdGuardStatsBlocked(val id: String, val blocked: Long)

/**
 * Everything the tab shows for one question. A list is `null` when it couldn't be read, and empty when there is nothing: the
 * tab says different things. [clients] and [encrypted] only come from the website.
 *
 * @param span the period these numbers are of; the one chosen on screen may already be another.
 * @param wholeHours "Last hour" from the official API: it counts whole clock hours from the first point on, so up to two hours.
 */
data class AdGuardStats(
    val span: AdGuardStatsSpan,
    val points: List<AdGuardStatsPoint>,
    val contents: List<AdGuardStatsContent>? = null,
    val companies: List<AdGuardStatsRow>? = null,
    val countries: List<AdGuardStatsRow>? = null,
    val domains: List<AdGuardStatsRow>? = null,
    val categories: List<AdGuardStatsBlocked>? = null,
    val clients: List<AdGuardStatsClient>? = null,
    val blocklists: List<AdGuardStatsBlocked>? = null,
    val encrypted: Long? = null,
    val wholeHours: Boolean = false,
) {
    // AdGuard's own totals are exactly these sums (live 2026-12-23), and only one of the two sources sends them.
    val requests: Long = points.sumOf { it.requests }

    /** Since when the numbers count, if that isn't what the period says ([wholeHours]). */
    val sinceMillis: Long? get() = if (wholeHours) points.firstOrNull()?.startMillis else null
    val blocked: Long = points.sumOf { it.blocked }
}

/** Rounded once from the counters: 5 of 932 is 1 %, 1 of 932 is 0 %. Nothing of nothing is 0. */
fun percentOf(part: Long, total: Long): Int = if (total <= 0) 0 else (part * 100.0 / total).roundToInt()

/**
 * Where a company's row leads; `null` when the log can't be asked for it. One **without** a name always can: its id is its site, and both logs
 * find a site by search. One with a name needs its id, and only the website's log takes ids.
 */
fun AdGuardStatsRow.companyPick(websiteLog: Boolean): AdGuardStatsPick.Company? =
    AdGuardStatsPick.Company(id, name).takeIf { id != null && (websiteLog || name == null) }

/** What was tapped in the Stats tab. */
sealed interface AdGuardStatsPick {
    data object All : AdGuardStatsPick
    data object Blocked : AdGuardStatsPick
    data class Content(val content: AdGuardLogContent) : AdGuardStatsPick
    data class Company(val id: String?, val name: String?) : AdGuardStatsPick
    data class Country(val code: String) : AdGuardStatsPick
    data class Domain(val name: String) : AdGuardStatsPick {
        override fun toString(): String = "Domain(****)"
    }

    /** @param id AdGuard's id of a parental category. */
    data class Category(val id: String) : AdGuardStatsPick
    data class Client(val asn: Long) : AdGuardStatsPick
}

/**
 * The log's filter that shows the requests behind a number: the same servers, devices, countries **and period** (the website's
 * own links lose the period). `null` when the log can't be asked for it, so that row must not look tappable.
 *
 * @param websiteLog the account can use the website's log; the official one ignores companies' and categories' ids it can't use
 *   and would answer with every request.
 * @param onlyBlocked only the requests of [pick] that were blocked.
 * @param sinceMillis since when the number counts, if not for exactly [span] (the official "Last hour"); the log then shows just as many.
 */
fun AdGuardLogFilter.forStatsPick(
    pick: AdGuardStatsPick,
    span: AdGuardStatsSpan,
    websiteLog: Boolean,
    onlyBlocked: Boolean = false,
    sinceMillis: Long? = null,
): AdGuardLogFilter? {
    val base = AdGuardLogFilter(
        period = sinceMillis?.let { AdGuardLogPeriod.Between(it, null) } ?: AdGuardLogPeriod.Last(span.logRange),
        servers = servers,
        devices = devices,
        countries = countries,
    )
    val filter = when (pick) {
        AdGuardStatsPick.All -> base
        AdGuardStatsPick.Blocked -> base.copy(status = AdGuardLogResult.Blocked)
        is AdGuardStatsPick.Content -> base.copy(contents = setOf(pick.content))
        is AdGuardStatsPick.Country -> base.copy(countries = setOf(pick.code))
        is AdGuardStatsPick.Domain -> base.copy(search = pick.name)
        is AdGuardStatsPick.Client -> base.copy(search = "AS${pick.asn}")
        is AdGuardStatsPick.Company -> when {
            pick.id == null -> null
            // Both logs ignore the id of a company AdGuard has no name for. That id is the company's site, so it can be searched.
            pick.name == null -> base.copy(search = pick.id)
            websiteLog -> base.copy(companies = mapOf(pick.id to pick.name))
            else -> null
        }
        is AdGuardStatsPick.Category ->
            AdGuardParentalCategory.fromApi(pick.id)?.takeIf { websiteLog }?.let { base.copy(categories = setOf(it)) }
    }
    return if (onlyBlocked) filter?.copy(status = AdGuardLogResult.Blocked) else filter
}
