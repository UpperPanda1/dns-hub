package org.rafee_m.dnshub.domain.adguard

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// The month's DNS requests (plan 2027-01-01-adguard-used-up-month). Above the plan's limit AdGuard goes on answering, but filters nothing.

enum class AdGuardRequestLimit { Fine, NearlyUsedUp, UsedUp }

/** From this share on the app warns. Our own number: AdGuard says nothing before the limit is reached. */
private const val NEARLY = 0.9

/**
 * How far the month's requests are used up; like the website, all of them used already counts as [AdGuardRequestLimit.UsedUp].
 *
 * @param limit 0 or less = a plan without a limit (AdGuard writes -1).
 */
fun adGuardRequestLimit(used: Long, limit: Long): AdGuardRequestLimit = when {
    limit <= 0 -> AdGuardRequestLimit.Fine
    used >= limit -> AdGuardRequestLimit.UsedUp
    used >= limit * NEARLY -> AdGuardRequestLimit.NearlyUsedUp
    else -> AdGuardRequestLimit.Fine
}

/** The first of the next month, on every plan. By UTC: that is where the counter began again on 2027-01-01 [live]. */
fun requestsStartAgain(nowMillis: Long): LocalDate =
    Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC).toLocalDate().withDayOfMonth(1).plusMonths(1)

/** @param startsAgain the day from which AdGuard filters again after [AdGuardRequestLimit.UsedUp]. */
data class AdGuardMonth(val limit: AdGuardRequestLimit, val startsAgain: LocalDate) {
    /** The day until which nothing is filtered; `null` while there are requests left. */
    val usedUpUntil: LocalDate? get() = startsAgain.takeIf { limit == AdGuardRequestLimit.UsedUp }
}

/** Used up stays so until AdGuard says otherwise; that there was room doesn't outlive a read that failed ([read] is `null`). */
fun monthAfterRead(read: AdGuardMonth?, before: AdGuardMonth?): AdGuardMonth? = read ?: before?.takeIf { it.limit == AdGuardRequestLimit.UsedUp }
