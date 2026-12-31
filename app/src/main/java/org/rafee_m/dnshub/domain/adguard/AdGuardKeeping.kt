package org.rafee_m.dnshub.domain.adguard

// What AdGuard keeps of an account's requests, and for how long (plan 2026-12-30-adguard-account-settings; measured live, docs/API.md §3.9
// "Account settings, measured"). The account decides that, not a server, so every page with requests or numbers depends on it.

/** How long the log or the statistics are kept: AdGuard's six values, shortest first. */
enum class AdGuardRetention(val apiValue: String, val millis: Long) {
    None("NONE", 0L),
    Hour1("HOUR_1", 3_600_000L),
    Hours24("HOURS_24", 86_400_000L),
    Days7("DAYS_7", 7 * 86_400_000L),
    Days30("DAYS_30", 30 * 86_400_000L),
    Days90("DAYS_90", 90 * 86_400_000L),
}

/**
 * Whether keeping things for [new] deletes some that are there now: AdGuard does so at once, and making the time longer again brings nothing back
 * (live 2026-12-30: 3,178 requests became 160 within two seconds). Without knowing how long they are kept now it may, so then it counts as yes.
 */
fun AdGuardRetention?.losesWith(new: AdGuardRetention): Boolean = this == null || new < this

/** `null` for a value AdGuard didn't send or added later: unknown, which is never the same as "none". */
fun adGuardRetention(apiValue: String?): AdGuardRetention? = AdGuardRetention.entries.firstOrNull { it.apiValue == apiValue }

/** Why the statistics aren't what they look like. */
enum class AdGuardCounting {
    /** "Log DNS requests" is off, which stops the statistics too: what is there is from before. */
    Stopped,

    /** The statistics are kept for no time: all there is is the hour that is still running. */
    CurrentHour,
}

/**
 * Each part is `null` while it isn't known, as always with an API key.
 *
 * @param logging "Log DNS requests".
 * @param log how long requests stay in the log.
 * @param statistics how long numbers stay in the statistics.
 */
data class AdGuardKeeping(val logging: Boolean?, val log: AdGuardRetention?, val statistics: AdGuardRetention?) {

    /** New requests don't get into the log. With the retention "None" they don't either, though the switch still says on. */
    val logsNothing: Boolean get() = logging == false || log == AdGuardRetention.None

    /** AdGuard has no requests at all. Not so with logging switched off: what was logged before stays (live 2026-12-30). */
    val logIsEmpty: Boolean get() = log == AdGuardRetention.None

    /** `null` when the statistics go on as usual, also with a log that keeps nothing, or when nobody knows. */
    val counting: AdGuardCounting?
        get() = when {
            logging == false -> AdGuardCounting.Stopped
            statistics == AdGuardRetention.None -> AdGuardCounting.CurrentHour
            else -> null
        }

    /** [period] goes back further than the log: a number from the statistics then leads to fewer requests than it says. */
    fun logIsShorterThan(period: AdGuardLogPeriod?): Boolean = log != null && period is AdGuardLogPeriod.Last && period.range.millis > log.millis
}

/** The periods worth offering for statistics that are kept this long, all while that isn't known. The current hour is always there. */
val AdGuardRetention?.spans: List<AdGuardStatsSpan>
    get() = AdGuardStatsSpan.entries.filter { it == AdGuardStatsSpan.Hour1 || this == null || it.logRange.millis <= millis }

/** The same for the log's periods. */
val AdGuardRetention?.ranges: List<AdGuardLogRange>
    get() = AdGuardLogRange.entries.filter { it <= AdGuardLogRange.Hour1 || this == null || it.millis <= millis }

/** This period, or the longest one that statistics kept for [retention] can fill. */
fun AdGuardStatsSpan.within(retention: AdGuardRetention?): AdGuardStatsSpan = minOf(this, retention.spans.last())
