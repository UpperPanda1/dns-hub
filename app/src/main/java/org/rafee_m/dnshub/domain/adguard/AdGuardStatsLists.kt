package org.rafee_m.dnshub.domain.adguard

// The two pages behind the Stats tab's cards, "Companies" and "Traffic destination" (plan 2026-12-24-adguard-companies-destinations).
// Both lists are read completely, so they can be sorted here, for both kinds of sign-in (measured: docs/API.md §3.3).

/**
 * One row of the Companies page.
 *
 * @param id what the log can be asked with. A company AdGuard has no name for has its site here (`signal.org`); a named one from the
 *   official API has none.
 * @param name `null` for a company AdGuard has no name for.
 * @param domains how many different names of this company were asked for.
 * @param topDomain the one asked for most.
 * @param topBlockedDomain the one blocked most; `null` for most companies, because nothing of them was blocked.
 */
data class AdGuardCompany(
    val id: String?,
    val name: String?,
    val requests: Long,
    val blocked: Long,
    val domains: Long,
    val topDomain: String?,
    val topBlockedDomain: String?,
) {
    /** Which sites were visited is personal data: never in a log line (CLAUDE.md §11). */
    override fun toString(): String = "AdGuardCompany(****)"
}

/** What kind of requests one company got: the website's cards "Top requested company" and "Top blocked company". */
data class AdGuardCompanyTypes(val id: String?, val name: String?, val contents: List<AdGuardStatsContent>) {
    override fun toString(): String = "AdGuardCompanyTypes(****)"
}

/**
 * @param topRequested [topBlocked] only from the website; `null` with an API key, and when the first company of that order has no name:
 *   the website then names the next one, which would contradict the rows.
 * @param complete `false` when there are more companies than were read: the rows don't add up to the total then.
 * @param sinceMillis since when "Last hour" counts, if that isn't the last sixty minutes (official API: whole clock hours).
 */
data class AdGuardCompanies(
    val rows: List<AdGuardCompany>,
    val topRequested: AdGuardCompanyTypes? = null,
    val topBlocked: AdGuardCompanyTypes? = null,
    val complete: Boolean = true,
    val sinceMillis: Long? = null,
)

/** Every destination country with its requests; [complete] and [sinceMillis] as in [AdGuardCompanies]. */
data class AdGuardDestinations(val rows: List<AdGuardStatsRow>, val complete: Boolean = true, val sinceMillis: Long? = null)

/** The website's two orders of the Companies page. */
enum class AdGuardCompanySort { Requests, Blocked }

/** The most first. Companies with equally many blocked requests are ordered by requests, as on the website (live 2026-12-24). */
fun List<AdGuardCompany>.sortedFor(sort: AdGuardCompanySort): List<AdGuardCompany> = when (sort) {
    AdGuardCompanySort.Requests -> sortedByDescending { it.requests }
    AdGuardCompanySort.Blocked -> sortedWith(compareByDescending<AdGuardCompany> { it.blocked }.thenByDescending { it.requests })
}
