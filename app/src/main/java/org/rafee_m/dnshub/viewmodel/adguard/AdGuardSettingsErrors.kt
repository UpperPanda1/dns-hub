package org.rafee_m.dnshub.viewmodel.adguard

import java.net.ConnectException
import java.net.UnknownHostException
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.countedUserRules

// What a failed AdGuard settings call means for a settings page (screens design §4.2), shared by every server
// settings page (Security, Blocklists, …) so they all say the same thing for the same answer. Moved out of
// AdGuardSettingsPageViewModel (plan 2026-12-18-adguard-blocklists, Task 1); since the merge with Slice 8.5 also used by
// AdGuardServerSettingsPage, with its LimitReached and Invalid cases.

/** Why a write didn't take: the page puts the control back and shows this as a snackbar message. */
internal fun ApiResult<*>.settingsWriteError(): AdGuardSettingWriteError = when (adGuardProblem()) {
    AdGuardProblem.Offline -> AdGuardSettingWriteError.Offline
    AdGuardProblem.Expired, AdGuardProblem.Forbidden, AdGuardProblem.PlanRequired ->
        AdGuardSettingWriteError.NotAllowed
    AdGuardProblem.NotFound -> AdGuardSettingWriteError.Gone
    AdGuardProblem.TooManyRequests -> AdGuardSettingWriteError.TooManyRequests
    is AdGuardProblem.LimitReached -> AdGuardSettingWriteError.LimitReached
    is AdGuardProblem.Invalid -> AdGuardSettingWriteError.Invalid
    AdGuardProblem.Unknown, null -> AdGuardSettingWriteError.Unknown
}

/**
 * Which of the two limits AdGuard meant when it refused [after], a list of user rules, as "limit reached": it answers the same for
 * too many rules and for too many comments and switched-off rules ([countedUserRules]). It can only be the one of which there are
 * more than [before]. An import can bring more of both: then the [free] places for rules decide (`null` when the plan's counter
 * isn't known). Only then, for the counter can be older than a rule added elsewhere.
 */
internal fun userRulesLimitError(before: List<String>, after: List<String>, free: Long? = null): AdGuardSettingWriteError {
    val counted = countedUserRules(after)
    val moreRules = counted > countedUserRules(before)
    val moreComments = after.size - counted > before.size - countedUserRules(before)
    val comments = moreComments && (!moreRules || (free != null && counted <= free))
    return if (comments) AdGuardSettingWriteError.CommentLimitReached else AdGuardSettingWriteError.LimitReached
}

/**
 * The request never left the phone (airplane mode, no route): nothing can have changed. Any other network failure may have come after
 * AdGuard got the request, for example while its answer was on the way.
 */
internal fun ApiResult<*>.wasNeverSent(): Boolean =
    this is ApiResult.NetworkFailure && (cause is UnknownHostException || cause is ConnectException)

/**
 * What a failed read shows in place of the page; `null` for success and for 404, which the page shows as "server
 * gone" instead.
 */
internal fun ApiResult<*>.settingsLoadError(): AdGuardLoadError? = when (adGuardProblem()) {
    null, AdGuardProblem.NotFound -> null
    AdGuardProblem.Offline -> AdGuardLoadError.Offline
    AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardLoadError.SignedOut
    else -> AdGuardLoadError.Unknown
}
