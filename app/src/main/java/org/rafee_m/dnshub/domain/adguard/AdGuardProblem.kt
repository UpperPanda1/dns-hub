package org.rafee_m.dnshub.domain.adguard

import org.rafee_m.dnshub.domain.ApiResult

/**
 * What went wrong with an AdGuard DNS request, in the terms the UI needs to pick a message
 * (plan §3.4, acceptance criterion AG-6). Each case maps to one string resource; the server's own text is never
 * shown.
 *
 * A `sealed interface` lets `when` list every case without an `else`, so adding a case later makes the compiler
 * point at every screen that must handle it (CLAUDE.md §9 "Outcomes are types").
 */
sealed interface AdGuardProblem {
    /** No connection or a timeout: "Check the connection and try again." */
    data object Offline : AdGuardProblem

    /**
     * 401: the key or token is no longer valid: "Sign in again." For a **private** dashboard call (`/api/…`) a 401
     * may only mean the private API changed: show that feature as unavailable, never sign out (plan R2).
     */
    data object Expired : AdGuardProblem

    /** 403 or `ACCESS_FORBIDDEN`: e.g. a VIEWER tried to change something. */
    data object Forbidden : AdGuardProblem

    /** 404: the server or device no longer exists (deleted on another device). */
    data object NotFound : AdGuardProblem

    /** `INSUFFICIENT_LICENSE_TYPE`: the plan doesn't include this feature. */
    data object PlanRequired : AdGuardProblem

    /**
     * A plan limit was reached (rules, devices, servers…); [field] names it when AdGuard says which. A bare 429 lands
     * here too: AdGuard documents 429 only for device/server/IP caps (docs/API.md §3.1).
     */
    data class LimitReached(val field: String?) : AdGuardProblem

    /** `TOO_MANY_REQUESTS`: wait before trying again; never retried automatically. */
    data object TooManyRequests : AdGuardProblem

    /** 400 with field errors: the named [fields] were refused. */
    data class Invalid(val fields: List<String>) : AdGuardProblem

    /** Anything else, including an unreadable answer and error codes added by AdGuard later. */
    data object Unknown : AdGuardProblem
}

private val LIMIT_CODES = setOf("FIELD_REACHED_LIMIT", "RESOURCE_REACHED_LIMIT")

/**
 * Classifies a finished request; `null` for [ApiResult.Success]. The order matters: specific error codes win over
 * the bare HTTP status (a 429 may carry `TOO_MANY_REQUESTS` or no body at all).
 */
fun ApiResult<*>.adGuardProblem(): AdGuardProblem? = when (this) {
    is ApiResult.Success -> null
    is ApiResult.NetworkFailure -> AdGuardProblem.Offline
    is ApiResult.SerializationFailure -> AdGuardProblem.Unknown
    is ApiResult.ServerFailure -> classify(this)
}

private fun classify(failure: ApiResult.ServerFailure): AdGuardProblem {
    val codes = failure.problems.map { it.code }.toSet()
    val limitProblem = failure.problems.firstOrNull { it.code in LIMIT_CODES && it.field != null }
        ?: failure.problems.firstOrNull { it.code in LIMIT_CODES }
    val fieldErrors = failure.problems.mapNotNull { it.field }
    return when {
        failure.status == 401 -> AdGuardProblem.Expired
        failure.status == 403 || "ACCESS_FORBIDDEN" in codes -> AdGuardProblem.Forbidden
        failure.status == 404 -> AdGuardProblem.NotFound
        "INSUFFICIENT_LICENSE_TYPE" in codes -> AdGuardProblem.PlanRequired
        "TOO_MANY_REQUESTS" in codes -> AdGuardProblem.TooManyRequests
        limitProblem != null -> AdGuardProblem.LimitReached(limitProblem.field)
        failure.status == 429 -> AdGuardProblem.LimitReached(field = null)
        failure.status == 400 && fieldErrors.isNotEmpty() -> AdGuardProblem.Invalid(fieldErrors)
        else -> AdGuardProblem.Unknown
    }
}
