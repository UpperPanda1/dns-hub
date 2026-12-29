package org.rafee_m.dnshub.data.adguard.settings

import kotlinx.coroutines.delay
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat

// Clearing logs and statistics, and removing all devices of a server (plan 2026-12-29-adguard-clear-and-remove, Task 1; docs/API.md §3.5
// "Server actions, measured"). None of it can be undone.

/**
 * Clears [what] of [scope] with the website's call. AdGuard starts a job and answers at once, so this asks until the job is done, usually 1 to 5 s.
 *
 * Statistics of the hour that is still running stay, though AdGuard calls the job done [live 2026-12-29].
 *
 * @return `false`: started, but AdGuard hasn't said that it is done.
 */
suspend fun AdGuardWebApi.clear(scope: AdGuardClearScope, what: AdGuardClearWhat): ApiResult<Boolean> {
    val mode = when (what) {
        AdGuardClearWhat.Logs -> "QUERY_LOG"
        AdGuardClearWhat.Statistics -> "STATS"
    }
    val started = adGuardApiCall {
        when (scope) {
            is AdGuardClearScope.Device -> clearDevice(scope.id, mode)
            is AdGuardClearScope.Server -> clearServer(scope.id, mode)
            AdGuardClearScope.Account -> clearAccount(mode)
        }.toAdGuardResult()
    }
    return when (started) {
        is ApiResult.Success -> ApiResult.Success(started.value.id?.let { isDone(it) } ?: false, started.status)
        is ApiResult.ServerFailure -> started
        is ApiResult.NetworkFailure -> started
        is ApiResult.SerializationFailure -> started
    }
}

/** A question that fails says nothing about the job, so it is asked again. */
private suspend fun AdGuardWebApi.isDone(operation: String): Boolean {
    repeat(ASKED) {
        val progress = adGuardApiCall { getOperation(operation).toAdGuardResult() }
        if ((progress as? ApiResult.Success)?.value?.done == true) return true
        delay(BETWEEN_MILLIS)
    }
    return false
}

private const val ASKED = 20
private const val BETWEEN_MILLIS = 750L

/** Clears the log of the whole account, with every kind of sign-in: the only one of these the official API has. */
suspend fun AdGuardApi.clearAccountLog(): ApiResult<Unit> = adGuardApiCall { clearQueryLog().toAdGuardEmptyResult() }

/**
 * Removes every device of server [serverId], their logs and statistics with them. Those of other servers stay, whatever the website says
 * [live 2026-12-29]. The addresses of removed devices go on answering, **unfiltered and without an error**.
 */
suspend fun AdGuardWebApi.removeAllDevices(serverId: String): ApiResult<Unit> = adGuardApiCall { removeDevices(serverId).toAdGuardEmptyResult() }
