package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.userRulesUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInput
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInputError
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType
import org.rafee_m.dnshub.domain.adguard.AdGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.addUserRule
import org.rafee_m.dnshub.domain.adguard.adGuardRulesText
import org.rafee_m.dnshub.domain.adguard.adGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.buildAdGuardRule
import org.rafee_m.dnshub.domain.adguard.removeUserRule
import org.rafee_m.dnshub.domain.adguard.replaceUserRule
import org.rafee_m.dnshub.domain.adguard.setUserRuleOn
import org.rafee_m.dnshub.domain.adguard.userRulesRisk

/** One change of this page, for [AdGuardUserRulesViewModel.risk]. */
sealed interface AdGuardUserRuleChange {
    data class Enable(val on: Boolean) : AdGuardUserRuleChange
    class Save(val type: AdGuardRuleType, val typed: String, val replacing: String? = null) : AdGuardUserRuleChange
    class SetOn(val stored: String, val on: Boolean) : AdGuardUserRuleChange
    class Delete(val stored: String) : AdGuardUserRuleChange

    /** An import or the editor: [after] is the whole list. */
    class All(val after: List<String>) : AdGuardUserRuleChange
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
 * @param bulk files, and the message with "Undo".
 * @param question the open question before an import; `null` when there is none, also while the rules aren't known yet.
 */
data class AdGuardUserRulesUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val rows: List<AdGuardUserRuleRow>? = null,
    val usage: AdGuardRulesUsage? = null,
    val bulk: AdGuardRulesBulkState = AdGuardRulesBulkState(),
    val question: AdGuardImportQuestion? = null,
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
    accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    usageCalls: AdGuardRulesUsageCalls,
    writes: AdGuardServerWrites,
    files: AdGuardDocuments,
    private val apiHost: String = ADGUARD_API_HOST,
    cpu: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val enabledRow = AdGuardSettingRegistry.userRulesEnabled
    private val page = AdGuardServerSettingsPage<Nothing>(viewModelScope, listOf(enabledRow), accounts, calls, writes)

    private val counter = AdGuardRulesCounter(viewModelScope, accounts, usageCalls)

    /** Many rules at once, files, and "Undo". */
    val bulk = AdGuardRulesBulk(
        scope = viewModelScope,
        page = page,
        files = files,
        cpu = cpu,
        free = { rules -> freeRulePlaces(counter.last.value?.of(page.state.value.account?.id), rules) },
        onChanged = counter::load,
    )

    /** All rules as one text. Apart from [state], or every key would build the list of rules again. */
    val editor = AdGuardRulesEditor(viewModelScope, bulk, cpu, ::shownRules)

    private var asked: AdGuardImportQuestion? = null

    val state: StateFlow<AdGuardUserRulesUiState> = combine(page.state, counter.last, bulk.state) { page, usage, bulk ->
        val rules = page.shownList(AdGuardSettingRegistry.userRules)
        val counted = usage?.of(page.account?.id)
        AdGuardUserRulesUiState(
            page = page,
            rows = rules?.map(::adGuardUserRuleRow),
            usage = counted,
            bulk = bulk,
            question = question(bulk.file, rules, counted, saving = page.saving != null),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardUserRulesUiState())

    /**
     * The question follows the rules on screen: when they change elsewhere, so do its numbers. Not while a change runs, for the
     * page shows that one at once, and the question would say "nothing new" about its own rules.
     */
    private fun question(file: AdGuardRuleLines?, rules: List<String>?, usage: AdGuardRulesUsage?, saving: Boolean): AdGuardImportQuestion? {
        val last = asked
        asked = when {
            file == null || rules == null -> null
            saving && last?.lines === file -> last
            else -> AdGuardImportQuestion(file, rules, usage)
        }
        return asked
    }

    private var shownServer: Pair<AccountId?, String?>? = null

    /** Called when the page appears. */
    fun open() {
        page.open()
        val server = page.state.value.account.let { it?.id to it?.profileId }
        if (shownServer != null && shownServer != server) {
            bulk.reset()
            editor.close()
        }
        shownServer = server
        counter.load()
    }

    /** Pull-to-refresh. */
    fun refresh() {
        page.refresh()
        counter.load()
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
    fun delete(stored: String): Boolean = bulk.change(AdGuardRulesDone.Deleted, removeUserRule(stored))

    /** Switches one rule on or off, as the website's checkbox does. Returns `false` when another change runs. */
    fun setOn(stored: String, on: Boolean): Boolean = change { setUserRuleOn(stored, on) } == AdGuardRuleSubmit.Sent

    /**
     * Whether [change] would block the address the app itself needs to reach AdGuard, or take away the rule that keeps it open, so
     * that the screen asks first: on a phone that uses this server the app couldn't take it back (plan 2026-12-24-adguard-access,
     * Task 5). `null`: nothing to ask. A pure check, made with the same edit the change would make.
     */
    fun risk(change: AdGuardUserRuleChange): AdGuardAccessRisk? {
        val rules = shownRules() ?: return null
        val on = page.state.value.values[enabledRow.id] ?: true
        val after = when (change) {
            is AdGuardUserRuleChange.Enable -> rules
            is AdGuardUserRuleChange.Save -> when (val input = check(change.type, change.typed, change.replacing)) {
                is AdGuardRuleInput.Invalid -> null
                is AdGuardRuleInput.Valid ->
                    (change.replacing?.let { replaceUserRule(it, input.rule) } ?: addUserRule(input.rule))(rules)
            }
            is AdGuardUserRuleChange.SetOn -> setUserRuleOn(change.stored, change.on)(rules)
            is AdGuardUserRuleChange.Delete -> removeUserRule(change.stored)(rules)
            is AdGuardUserRuleChange.All -> change.after
        } ?: return null
        return userRulesRisk(on, rules, if (change is AdGuardUserRuleChange.Enable) change.on else on, after, apiHost)
    }

    /** The same for "Undo": it can bring back a rule that blocks AdGuard's address, or take away the one that keeps it open. */
    fun undoRisk(): AdGuardAccessRisk? = bulk.undoRules()?.let { risk(AdGuardUserRuleChange.All(it)) }

    /** The rules as the text of a file; `null` while they aren't known. */
    fun rulesText(): String? = shownRules()?.let(::adGuardRulesText)

    /** After the page showed the notice. */
    fun consumeNotice() = page.consumeNotice()

    private fun shownRules(): List<String>? = page.state.value.shownList(AdGuardSettingRegistry.userRules)

    private fun change(edit: () -> (List<String>) -> List<String>?): AdGuardRuleSubmit =
        if (bulk.change(what = null, edit())) AdGuardRuleSubmit.Sent else AdGuardRuleSubmit.Busy

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardUserRulesViewModel needs the Application"
                }
                AdGuardUserRulesViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    usageCalls = object : AdGuardRulesUsageCalls {
                        override suspend fun usage(account: AccountId) = ApiClient.adGuardApiFor(account).userRulesUsage()
                    },
                    writes = ApiClient.adGuardServerWrites,
                    files = AndroidAdGuardDocuments(application),
                )
            }
        }
    }
}
