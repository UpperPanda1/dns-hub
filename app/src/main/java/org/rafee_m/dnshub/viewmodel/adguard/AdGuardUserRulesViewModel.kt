package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardUserRulesUsage
import org.rafee_m.dnshub.data.adguard.account.userRulesUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInput
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInputError
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType
import org.rafee_m.dnshub.domain.adguard.AdGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.addUserRule
import org.rafee_m.dnshub.domain.adguard.adGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.buildAdGuardRule
import org.rafee_m.dnshub.domain.adguard.removeUserRule
import org.rafee_m.dnshub.domain.adguard.replaceUserRule
import org.rafee_m.dnshub.domain.adguard.setUserRuleOn

/** The account's rule counter (production: `ApiClient.adGuardApiFor(account).userRulesUsage()`). */
interface AdGuardUserRulesUsageCalls {
    suspend fun usage(account: AccountId): ApiResult<AdGuardUserRulesUsage>
}

/** What became of a rule the user saved in the dialog. */
sealed interface AdGuardRuleSubmit {
    /** On its way (or nothing to change); the dialog closes and the page shows the outcome. */
    data object Sent : AdGuardRuleSubmit

    /** Not now: another change runs, or the page doesn't know the rules. The dialog stays open. */
    data object Busy : AdGuardRuleSubmit

    /** What was typed can't be stored; the dialog shows why. */
    data class Invalid(val error: AdGuardRuleInputError) : AdGuardRuleSubmit
}

/**
 * @param page the shared settings-page state (account, server, loading, the page switch, saving, notices).
 * @param rows the server's rules in AdGuard's order, read as the website does; `null` while unknown (not loaded yet,
 *   or the read lacked the list: never shown as "no rules").
 * @param usage the account's rule counter; `null` when it couldn't be read (the page then shows no counter).
 */
data class AdGuardUserRulesUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val rows: List<AdGuardUserRuleRow>? = null,
    val usage: AdGuardUserRulesUsage? = null,
)

/**
 * Settings → User rules (plan 2026-12-18-adguard-user-rules, Task 4; screens design §7.8).
 *
 * The page logic is the shared [AdGuardServerSettingsPage]; every change to the list goes through its `editList`,
 * so it is made on the list **as AdGuard stores it now** (a rule added on the website meanwhile survives) and the
 * page shows the re-read. The functions here only check what was typed and say which change to make: the pure rules
 * live in `domain/adguard/AdGuardUserRules.kt`.
 *
 * [state] is a `combine` of the page's state and the counter, turned back into a `StateFlow` with `stateIn`
 * (https://kotlinlang.org/docs/flow.html#composing-multiple-flows). `SharingStarted.Eagerly`: the combination costs
 * nothing (no request), and `state.value` stays current even before the screen collects it.
 */
class AdGuardUserRulesViewModel(
    private val accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    private val usageCalls: AdGuardUserRulesUsageCalls,
    writes: AdGuardServerWrites,
) : ViewModel() {

    private val enabledRow = AdGuardSettingRegistry.userRulesEnabled
    private val page = AdGuardServerSettingsPage<Nothing>(viewModelScope, listOf(enabledRow), accounts, calls, writes)

    /** The last counter read, with the account it belongs to, so another account's count is never shown. */
    private val usage = MutableStateFlow<Pair<AccountId, AdGuardUserRulesUsage>?>(null)
    private var usageJob: Job? = null

    val state: StateFlow<AdGuardUserRulesUiState> = combine(page.state, usage) { page, usage ->
        AdGuardUserRulesUiState(
            page = page,
            rows = page.settings?.userRules?.rules?.map(::adGuardUserRuleRow),
            usage = usage?.takeIf { it.first == page.account?.id }?.second,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardUserRulesUiState())

    /** Called when the page appears. */
    fun open() {
        page.open()
        loadUsage()
    }

    /** Pull-to-refresh. */
    fun refresh() {
        page.refresh()
        loadUsage()
    }

    /** The page's switch: all rules on or off (only `user_rules_settings.enabled` is written). */
    fun setEnabled(on: Boolean) = page.set(enabledRow, on)

    /**
     * What the dialog would store for [typed] as [type]; [replacing] is the stored rule being edited. For the dialog
     * to show its error while the user types: a pure check, no request.
     */
    fun check(type: AdGuardRuleType, typed: String, replacing: String? = null): AdGuardRuleInput =
        buildAdGuardRule(type, typed, shownRules().orEmpty(), replacing)

    /** Adds a rule at the top of the list. */
    fun add(type: AdGuardRuleType, typed: String): AdGuardRuleSubmit {
        if (shownRules() == null) return AdGuardRuleSubmit.Busy
        return when (val input = check(type, typed)) {
            is AdGuardRuleInput.Invalid -> AdGuardRuleSubmit.Invalid(input.error)
            is AdGuardRuleInput.Valid -> change { addUserRule(input.rule) }
        }
    }

    /** Changes the rule stored as [stored] in place; an edit that changes nothing the page shows sends nothing. */
    fun edit(stored: String, type: AdGuardRuleType, typed: String): AdGuardRuleSubmit {
        if (shownRules() == null) return AdGuardRuleSubmit.Busy
        return when (val input = check(type, typed, replacing = stored)) {
            is AdGuardRuleInput.Invalid -> AdGuardRuleSubmit.Invalid(input.error)
            is AdGuardRuleInput.Valid -> {
                val before = adGuardUserRuleRow(stored)
                val after = adGuardUserRuleRow(input.rule)
                // "! note" opened and saved as "note" builds "!note": the same comment, so nothing to send.
                if (before.kind == after.kind && before.shown == after.shown && before.on == after.on) {
                    AdGuardRuleSubmit.Sent
                } else {
                    change { replaceUserRule(stored, input.rule) }
                }
            }
        }
    }

    /** Deletes one rule stored as [stored]. Returns `false` when another change runs. */
    fun delete(stored: String): Boolean = change { removeUserRule(stored) } == AdGuardRuleSubmit.Sent

    /** Switches one rule on or off, as the website's checkbox does. Returns `false` when another change runs. */
    fun setOn(stored: String, on: Boolean): Boolean = change { setUserRuleOn(stored, on) } == AdGuardRuleSubmit.Sent

    /** After the page showed the notice. */
    fun consumeNotice() = page.consumeNotice()

    private fun shownRules(): List<String>? = page.state.value.settings?.userRules?.rules

    private fun change(edit: () -> (List<String>) -> List<String>?): AdGuardRuleSubmit {
        val started = page.editList(AdGuardSettingRegistry.userRules, edit(), onDone = ::loadUsage)
        return if (started) AdGuardRuleSubmit.Sent else AdGuardRuleSubmit.Busy
    }

    /** Reads the counter for the active AdGuard account; a failure hides the counter and never blocks the page. */
    private fun loadUsage() {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id
        usageJob?.cancel()
        if (account == null) {
            usage.value = null
            return
        }
        usageJob = viewModelScope.launch {
            val result = usageCalls.usage(account)
            usage.value = (result as? ApiResult.Success)?.value?.let { account to it }
        }
    }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardUserRulesViewModel needs the Application"
                }
                AdGuardUserRulesViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    usageCalls = object : AdGuardUserRulesUsageCalls {
                        override suspend fun usage(account: AccountId) = ApiClient.adGuardApiFor(account).userRulesUsage()
                    },
                    writes = ApiClient.adGuardServerWrites,
                )
            }
        }
    }
}
