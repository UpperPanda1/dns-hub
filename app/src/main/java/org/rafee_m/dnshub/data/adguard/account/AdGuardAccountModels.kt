package org.rafee_m.dnshub.data.adguard.account

import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.adGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.requestsStartAgain

/**
 * App models for an AdGuard DNS account, mapped from the official API's DTOs (CLAUDE.md §9: DTOs stay in
 * `data/adguard/api/`, screens get these). Every field is already checked and non-null, so the UI never has to
 * guess what a missing value means.
 */

/**
 * One DNS server ("profile" in NextDNS terms): a set of filtering settings that devices connect to.
 *
 * @param devicesCount from `devices_count`; the v2 list's `device_ids` is always empty [live 2026-12-01], so it is
 *   never used.
 * @param protectionEnabled the server's own switch; `null` when AdGuard didn't say, which isn't "off". The account's switch overrides it
 *   and doesn't show here.
 * @param filtersNothing the pages that filter are all off or empty, whatever [protectionEnabled] says; `false` also when AdGuard didn't say.
 *   `null` when all it has are own lists of which nobody knows whether they work: then "protected" may not be said either.
 * @param customLists whether the account's own lists work, by id; empty when no server uses one, or AdGuard didn't answer.
 */
data class AdGuardServer(
    val id: String,
    val name: String,
    val isDefault: Boolean,
    val devicesCount: Int,
    val protectionEnabled: Boolean?,
    val filtersNothing: Boolean? = false,
    val customLists: Map<String, AdGuardCustomListState> = emptyMap(),
)

/** One `{used, limit}` pair of the account's plan limits. Counters are `Long` (CLAUDE.md §9). */
data class AdGuardUsage(val used: Long, val limit: Long)

/** What these requests mean for the month that runs at [nowMillis]. */
fun AdGuardUsage.month(nowMillis: Long): AdGuardMonth = AdGuardMonth(adGuardRequestLimit(used, limit), requestsStartAgain(nowMillis))

/**
 * A page's rule counter (User rules): the account's rules over **all** servers against the plan's limit (the limit is
 * account-wide, live 2026-12-18), and how many servers there are (`null` when AdGuard didn't say), so the page can say
 * that the count covers them all.
 */
data class AdGuardRulesUsage(val rules: AdGuardUsage, val servers: Long?)

/**
 * The plan, as AdGuard names it. Both are AdGuard's own constants (`STARTER`, `PERSONAL`, …; `VALID`, `EXPIRED`,
 * `BLOCKED`), kept as strings so a new value can't break the app; `null` when the licence couldn't be read.
 */
data class AdGuardPlan(val type: String?, val status: String?)

/** What the account page shows besides the e-mail: the plan and how much of each limit is used. */
data class AdGuardAccountOverview(
    val plan: AdGuardPlan,
    val requests: AdGuardUsage?,
    val devices: AdGuardUsage?,
    val servers: AdGuardUsage?,
    val userRules: AdGuardUsage?,
    val accessRules: AdGuardUsage?,
    val dedicatedIpv4: AdGuardUsage?,
)
