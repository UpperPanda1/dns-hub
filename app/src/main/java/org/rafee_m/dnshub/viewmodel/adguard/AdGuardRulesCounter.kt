package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The account's rule counter (production: e.g. `ApiClient.adGuardApiFor(account).userRulesUsage()`). */
interface AdGuardRulesUsageCalls {
    suspend fun usage(account: AccountId): ApiResult<AdGuardRulesUsage>
}

/**
 * The "7 of 100" of a settings page, read beside the page itself and again after each change.
 *
 * A plain class run in its ViewModel's [scope], like [AdGuardServerSettingsPage]: it ends with the ViewModel. A counter that
 * can't be read is hidden and never blocks the page.
 */
class AdGuardRulesCounter(
    private val scope: CoroutineScope,
    private val accounts: AccountRepository,
    private val calls: AdGuardRulesUsageCalls,
) {
    /** One answer with the account it belongs to, so another account's count is never shown. */
    data class Reading(val account: AccountId, val usage: AdGuardRulesUsage) {
        /** The count, if it is the one of the account on screen. */
        fun of(shown: AccountId?): AdGuardRulesUsage? = usage.takeIf { account == shown }
    }

    private val _last = MutableStateFlow<Reading?>(null)
    val last: StateFlow<Reading?> = _last.asStateFlow()
    private var job: Job? = null

    /** Reads the counter for the active AdGuard account. */
    fun load() {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id
        job?.cancel()
        if (account == null) {
            _last.value = null
            return
        }
        job = scope.launch {
            _last.value = (calls.usage(account) as? ApiResult.Success)?.let { Reading(account, it.value) }
        }
    }
}
