package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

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
 * What a failed read shows in place of the page; `null` for success and for 404, which the page shows as "server
 * gone" instead.
 */
internal fun ApiResult<*>.settingsLoadError(): AdGuardLoadError? = when (adGuardProblem()) {
    null, AdGuardProblem.NotFound -> null
    AdGuardProblem.Offline -> AdGuardLoadError.Offline
    AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardLoadError.SignedOut
    else -> AdGuardLoadError.Unknown
}
