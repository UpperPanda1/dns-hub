package org.rafee_m.dnshub.domain.adguard

// AdGuard's query log as the Logs tab shows it (plan 2026-12-23-adguard-logs, Task 2; AdGuard plan §0.16 N3, N5, N6;
// facts [live 2026-12-23] in docs/API.md §3.3). Pure Kotlin, no Android: what an answer means, and which requests
// belong together in one row.

/** What happened to a request, in the website's four words. */
enum class AdGuardLogResult { Processed, Blocked, Unblocked, Modified }

/** Who decided it (`FilteringActionSource`, 12 values in OpenAPI v1.17.4). */
enum class AdGuardLogSource(val apiValue: String) {
    Blocklist("FILTERS"),
    UserRule("USER_FILTER"),
    Security("SAFEBROWSING"),
    SafeSearch("PARENTAL_SAFE_SEARCH"),
    YouTube("PARENTAL_YOUTUBE"),
    Adult("PARENTAL_ADULT"),
    Service("PARENTAL_BLOCKED_SERVICE"),
    Category("PARENTAL_FILTERING_CATEGORY"),
    Schedule("PARENTAL_SCHEDULE"),
    NewDomain("NEWLY_REGISTERED_DOMAINS"),
    Typosquatting("TYPOSQUATTING"),
    Homoglyph("HOMOGLYPH"),
    ;

    companion object {
        /** `null` for no reason, or one AdGuard adds later: the row then says only what happened. */
        fun fromApi(value: String?): AdGuardLogSource? = entries.firstOrNull { it.apiValue == value }
    }
}

/** What kind of site it was (`CategoryType`); the website calls it "Request type". */
enum class AdGuardLogContent(val apiValue: String) {
    Ads("ADS"),
    Trackers("TRACKERS"),
    SocialMedia("SOCIAL_MEDIA"),
    Cdn("CDN"),
    Other("OTHERS"),
    ;

    companion object {
        fun fromApi(value: String?): AdGuardLogContent? = entries.firstOrNull { it.apiValue == value }
    }
}

/**
 * What happened, from AdGuard's status **and** source (N3).
 *
 * AdGuard logs a site stopped by "Block adult websites" as `MODIFIED`, because it answered with the address of its
 * block page instead of refusing. For the user that is a blocked site, so it counts as [AdGuardLogResult.Blocked];
 * so do threats and new domains, which the website labels as their own kinds of "modified" (not seen live). Safe search and
 * YouTube mode are `MODIFIED` too, but there the site opens: they stay [AdGuardLogResult.Modified].
 */
fun adGuardLogResult(status: String?, source: AdGuardLogSource?): AdGuardLogResult = when (status) {
    "REQUEST_BLOCKED", "RESPONSE_BLOCKED" -> AdGuardLogResult.Blocked
    "REQUEST_ALLOWED", "RESPONSE_ALLOWED" -> AdGuardLogResult.Unblocked
    "MODIFIED" -> when (source) {
        AdGuardLogSource.Adult, AdGuardLogSource.Security, AdGuardLogSource.NewDomain,
        AdGuardLogSource.Typosquatting, AdGuardLogSource.Homoglyph,
        -> AdGuardLogResult.Blocked
        AdGuardLogSource.Blocklist, AdGuardLogSource.UserRule, AdGuardLogSource.SafeSearch,
        AdGuardLogSource.YouTube, AdGuardLogSource.Service, AdGuardLogSource.Category, AdGuardLogSource.Schedule, null,
        -> AdGuardLogResult.Modified
    }
    // "NONE", "UNKNOWN", nothing, or a status AdGuard adds later.
    else -> AdGuardLogResult.Processed
}

/**
 * A DNS response code by its usual name: `RcodeSuccess` → `NOERROR`, as on the website. An unknown one keeps its own
 * name without the prefix; `null` when AdGuard sent none.
 */
fun adGuardResponseCode(apiValue: String?): String? = when (val code = apiValue?.trim()?.removePrefix("Rcode")) {
    null, "" -> null
    "Success" -> "NOERROR"
    "FormatError" -> "FORMERR"
    "ServerFailure" -> "SERVFAIL"
    "NameError" -> "NXDOMAIN"
    "NotImplemented" -> "NOTIMP"
    "Refused" -> "REFUSED"
    else -> code.uppercase()
}

/**
 * Where a request came from. **Personal data** (`network` can hold a street address, AdGuard plan §0.14 L9): shown only after
 * "Show network details", never logged; [toString] hides it.
 *
 * @param ipAddress only with "Log IP addresses" on, and only from the website's log; the same for [city].
 */
data class AdGuardLogClient(
    val country: String? = null,
    val city: String? = null,
    val network: String? = null,
    val asn: Long? = null,
    val ipAddress: String? = null,
) {
    val isEmpty: Boolean get() = country == null && city == null && network == null && asn == null && ipAddress == null

    override fun toString(): String = "AdGuardLogClient(****)"
}

/**
 * One logged request.
 *
 * @param id the website's `unique_id`; `null` from the official log, which has no id.
 * @param domain in Unicode, as AdGuard logs it ([adGuardAsciiDomain] gives the real form of an international name).
 * @param deviceName from the website's log; the official one has only the id.
 * @param company its name (website), or AdGuard's id for it (official).
 * @param serverId [serverName] whose log it is in; the name only from the website's log.
 * @param blocklistId [rule] [serviceId] [categoryId] what [source] refers to, when AdGuard says it.
 */
data class AdGuardLogEntry(
    val timeMillis: Long,
    val domain: String,
    val result: AdGuardLogResult = AdGuardLogResult.Processed,
    val source: AdGuardLogSource? = null,
    val id: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val serverId: String? = null,
    val serverName: String? = null,
    val blocklistId: String? = null,
    val rule: String? = null,
    val serviceId: String? = null,
    val categoryId: String? = null,
    val requestType: String? = null,
    val responseCode: String? = null,
    val protocol: String? = null,
    val content: AdGuardLogContent? = null,
    val company: String? = null,
    val dnssec: Boolean? = null,
    val destinationCountry: String? = null,
    val client: AdGuardLogClient = AdGuardLogClient(),
) {
    /** Which site a device asked for, and when, is personal data: never in a log line or crash report. */
    override fun toString(): String = "AdGuardLogEntry(result=$result, source=$source)"
}

/**
 * One row of the list: one request, or the repeated lookups of one visit folded together (N5), newest first.
 *
 * @param key unique in the list and unchanged when older pages arrive; Compose needs both (a `LazyColumn` doesn't
 *   allow the same key twice).
 */
data class AdGuardLogRow(val key: String, val entries: List<AdGuardLogEntry>) {
    val newest: AdGuardLogEntry get() = entries.first()

    /** The record types asked for ("A", "HTTPS", "AAAA"), each once, in the order they were asked. */
    val requestTypes: List<String> get() = entries.asReversed().mapNotNull { it.requestType }.distinct()

    override fun toString(): String = "AdGuardLogRow(${entries.size} requests, ${newest.result})"
}

/** Lookups at most this far apart (from the row's newest) can be one visit. */
const val ADGUARD_LOG_FOLD_MILLIS = 2_000L

/**
 * These rows followed by the next, older requests [next], with repeated lookups folded.
 *
 * Opening one site asks for its IPv4 address (A), its IPv6 address (AAAA) and its HTTPS record, often twice: of 16,100
 * real rows, 6,108 repeated the one above. A request joins the row above it when device, name and everything about the
 * result are the same and it is at most [ADGUARD_LOG_FOLD_MILLIS] older than that row's newest request. Only neighbours
 * fold, so the order never changes, and a blocked request is never hidden behind a processed one. It works across
 * pages: a visit cut in two by a page end gives the same rows as in one page.
 *
 * @param fold `false` for the website's view, one row per request ("Group requests" off).
 */
fun List<AdGuardLogRow>.plusLogEntries(next: List<AdGuardLogEntry>, fold: Boolean = true): List<AdGuardLogRow> {
    if (next.isEmpty()) return this
    val rows = toMutableList()
    val keys = mapTo(HashSet(size + next.size)) { it.key }
    next.forEach { entry ->
        val last = rows.lastOrNull()
        if (fold && last != null && entry.belongsTo(last.newest)) {
            rows[rows.lastIndex] = last.copy(entries = last.entries + entry)
        } else {
            rows += AdGuardLogRow(key = uniqueKey(entry, keys), entries = listOf(entry))
        }
    }
    return rows
}

/**
 * These rows with the [newer] requests (newest first) on top.
 *
 * A visit can be split between the two: some of its lookups were here already, the rest arrived now. If all of them fit
 * one row they become one, and that row **keeps its key**, because Compose holds the list's place by the key of the first
 * visible row: a new key there would make the list jump. An entry with an [AdGuardLogEntry.id] that is already shown is
 * left out, as the website does.
 */
fun List<AdGuardLogRow>.withNewerLogEntries(newer: List<AdGuardLogEntry>, fold: Boolean = true): List<AdGuardLogRow> {
    if (newer.isEmpty()) return this
    val known = flatMapTo(HashSet()) { row -> row.entries.mapNotNull { it.id } }
    val top = emptyList<AdGuardLogRow>().plusLogEntries(newer.filterNot { it.id != null && it.id in known }, fold)
    if (top.isEmpty()) return this
    val first = firstOrNull()
    val oldest = top.last()
    if (fold && first != null && first.entries.all { it.belongsTo(oldest.newest) }) {
        return top.dropLast(1).keyedApartFrom(this) + first.copy(entries = oldest.entries + first.entries) + drop(1)
    }
    return top.keyedApartFrom(this) + this
}

/** The same requests, folded or not: the "Group requests" switch needs no request of its own. */
fun List<AdGuardLogRow>.regrouped(fold: Boolean): List<AdGuardLogRow> =
    emptyList<AdGuardLogRow>().plusLogEntries(flatMap { it.entries }, fold)

/** Keys that [others] use already get a counter: a list never holds one twice (N6). */
private fun List<AdGuardLogRow>.keyedApartFrom(others: List<AdGuardLogRow>): List<AdGuardLogRow> {
    val taken = others.mapTo(HashSet(others.size + size)) { it.key }
    return map { it.copy(key = uniqueKey(it.newest, taken)) }
}

private fun AdGuardLogEntry.belongsTo(newest: AdGuardLogEntry): Boolean =
    newest.timeMillis - timeMillis in 0..ADGUARD_LOG_FOLD_MILLIS &&
        deviceId == newest.deviceId &&
        domain == newest.domain &&
        result == newest.result &&
        source == newest.source &&
        blocklistId == newest.blocklistId &&
        rule == newest.rule &&
        serviceId == newest.serviceId &&
        categoryId == newest.categoryId

/** The log has exact duplicates (N6: 187 of 16,100), so a key that exists already gets a counter. */
private fun uniqueKey(entry: AdGuardLogEntry, taken: MutableSet<String>): String {
    val base = entry.id ?: "${entry.deviceId}|${entry.domain}|${entry.timeMillis}|${entry.result}"
    var key = base
    var copy = 2
    while (!taken.add(key)) key = "$base|${copy++}"
    return key
}
