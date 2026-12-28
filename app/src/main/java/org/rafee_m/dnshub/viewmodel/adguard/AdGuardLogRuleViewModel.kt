package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.network.isPublicSuffix
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleAction
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleOptions
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInput
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType
import org.rafee_m.dnshub.domain.adguard.AdGuardUserRulesChange
import org.rafee_m.dnshub.domain.adguard.adGuardLogRuleOptions
import org.rafee_m.dnshub.domain.adguard.addUserRule
import org.rafee_m.dnshub.domain.adguard.blockDomainEdit
import org.rafee_m.dnshub.domain.adguard.buildAdGuardRule
import org.rafee_m.dnshub.domain.adguard.domainLevels
import org.rafee_m.dnshub.domain.adguard.removeUserRuleCopies
import org.rafee_m.dnshub.domain.adguard.ruleWinningOver
import org.rafee_m.dnshub.domain.adguard.unblockDomainEdit
import org.rafee_m.dnshub.domain.adguard.undoUserRulesEdit
import org.rafee_m.dnshub.domain.adguard.userRulesChange
import org.rafee_m.dnshub.domain.adguard.userRulesRisk

/** What was changed, for the message on the Logs tab. */
enum class AdGuardLogRuleDone { Blocked, Unblocked, CustomAdded, Removed, Undone }

/** Shown on the tab once the details are closed; cleared by [AdGuardLogRuleViewModel.consumeMessage]. */
sealed interface AdGuardLogRuleMessage {
    data class Done(val what: AdGuardLogRuleDone, val canUndo: Boolean) : AdGuardLogRuleMessage
    data class Failed(val error: AdGuardSettingWriteError, val canUndo: Boolean = false) : AdGuardLogRuleMessage
}

/** One change the details can make, for [AdGuardLogRuleViewModel.risk]. */
sealed interface AdGuardLogRuleChange {
    /** "Block domain" or "Unblock domain", whichever is offered. */
    data object Act : AdGuardLogRuleChange
    data object Remove : AdGuardLogRuleChange
    data object Enable : AdGuardLogRuleChange
    class Create(val type: AdGuardRuleType, val typed: String) : AdGuardLogRuleChange
}

/** The change on its way, so that its own button shows the progress; [Other] has none (Enable, Create rule, Undo). */
enum class AdGuardLogRuleRunning { Act, Remove, Other }

/** Why the open details still show their buttons after a tap. */
sealed interface AdGuardLogRuleProblem {
    /** The server had such a rule already; the details now show it. */
    data object AlreadyThere : AdGuardLogRuleProblem
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardLogRuleProblem
}

/**
 * @param row the request whose details are open; `null` = closed.
 * @param rules the rules of the **row's** server as last read; `null` until then.
 * @param rulesOn that server's "User rules" switch.
 * @param activeLists the blocklists that are on there, by id.
 * @param options what the details offer; `null` while the rules aren't known.
 * @param levels the choices of "Select domain level".
 * @param running the change on its way, maybe one begun in details that are closed by now: all buttons wait.
 */
data class AdGuardLogRuleUiState(
    val row: AdGuardLogRow? = null,
    val loading: Boolean = false,
    val error: AdGuardLoadError? = null,
    val rules: List<String>? = null,
    val rulesOn: Boolean? = null,
    val activeLists: List<String> = emptyList(),
    val options: AdGuardLogRuleOptions? = null,
    val levels: List<String> = emptyList(),
    val running: AdGuardLogRuleRunning? = null,
    val problem: AdGuardLogRuleProblem? = null,
    val message: AdGuardLogRuleMessage? = null,
) {
    val saving: Boolean get() = running != null

    /** Rules and levels say which sites somebody uses: never in a log line or crash report. */
    override fun toString(): String =
        "AdGuardLogRuleUiState(open=${row != null}, loading=$loading, error=$error, rules=${rules?.size}, running=$running, message=$message)"
}

/**
 * The details of a logged request: which own rule decides about its site, and blocking, unblocking, removing that rule or
 * creating another (plan 2026-12-23-adguard-log-rules, Task 2).
 *
 * **Which server:** the one in the row. With the filter "All servers" that needn't be the one being configured, so the
 * shared settings page logic (always the configured server) isn't used here.
 *
 * **When it asks:** nothing before details open; then one read of the server's settings. Each change goes through
 * `editList`: it is made on the list as AdGuard stores it at that moment, and the re-read decides whether it worked.
 *
 * **Closing** drops a read but never a write: the user asked for the change, so it ends and its result is shown on the tab.
 *
 * **Several accounts:** every call names the account and server it began with. Another account or server in use forgets
 * everything here, the undo included; a write still running ends for its own account and tells nobody.
 *
 * @param isPublicSuffix `co.uk` and the like; reads a file the first time, so it runs on [ioDispatcher].
 */
class AdGuardLogRuleViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardServerSettingsCalls,
    private val writes: AdGuardServerWrites,
    private val isPublicSuffix: (String) -> Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val apiHost: String = ADGUARD_API_HOST,
) : ViewModel() {

    private data class Target(val account: AccountId, val serverId: String)

    /** @param risk what taking [change] back could do to the address the app needs. */
    private class Undo(val target: Target, val change: AdGuardUserRulesChange, val risk: AdGuardAccessRisk?)

    private val _state = MutableStateFlow(AdGuardLogRuleUiState())
    val state: StateFlow<AdGuardLogRuleUiState> = _state.asStateFlow()

    /** The account and server in use; a change of either starts everything over. */
    private var inUse: Target? = null
    private var target: Target? = null
    private var loadJob: Job? = null
    private var undo: Undo? = null

    /** Which write may still report: raised when everything is forgotten. */
    private var generation = 0

    init {
        viewModelScope.launch {
            accounts.active.collect { account ->
                val now = account.inUse()
                if (now != inUse) reset()
                inUse = now
            }
        }
    }

    /** Shows the details of [row] and reads its server's rules. */
    fun open(row: AdGuardLogRow) {
        val account = accounts.active.value.inUse()?.account ?: return
        target = row.newest.serverId?.let { Target(account, it) }
        _state.update { AdGuardLogRuleUiState(row = row, running = it.running, message = it.message) }
        load()
    }

    fun retry() = load()

    fun close() {
        loadJob?.cancel()
        target = null
        _state.update { AdGuardLogRuleUiState(running = it.running, message = it.message) }
    }

    private fun load() {
        val from = target ?: return
        val row = _state.value.row ?: return
        loadJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        // Cancelled by the next open(), close() or reset(), so its answer can only reach the row it was asked for.
        loadJob = viewModelScope.launch {
            val (settings, levels) = coroutineScope {
                val settings = async { calls.read(from.account, from.serverId) }
                val levels = async(ioDispatcher) { domainLevels(row.newest.domain, isPublicSuffix) }
                settings.await() to levels.await()
            }
            _state.update { it.copy(loading = false, levels = levels) }
            when (settings) {
                is ApiResult.Success -> show(settings.value)
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    _state.update { it.copy(error = settings.settingsLoadError() ?: AdGuardLoadError.Unknown) }
            }
        }
    }

    /** What the open details offer, from the server's settings as just read. */
    private fun show(settings: AdGuardServerSettingsSnapshot) {
        val rules = settings.userRules?.rules
        val on = settings.userRules?.enabled ?: true
        _state.update { state ->
            state.copy(
                rules = rules,
                rulesOn = on,
                activeLists = settings.filterLists?.takeIf { it.enabled != false }?.lists.orEmpty().filter { it.enabled }.map { it.id },
                options = if (rules != null && state.row != null) adGuardLogRuleOptions(state.row.newest, rules, on) else null,
                error = if (rules == null) AdGuardLoadError.Unknown else null,
            )
        }
    }

    // --- changes ---

    /** "Block domain" or "Unblock domain", whichever is offered. */
    fun act() {
        val options = _state.value.options ?: return
        val name = options.name ?: return
        when (options.action ?: return) {
            AdGuardLogRuleAction.Block -> change(AdGuardLogRuleDone.Blocked, blockDomainEdit(name), AdGuardLogRuleRunning.Act)
            AdGuardLogRuleAction.Unblock -> change(AdGuardLogRuleDone.Unblocked, unblockDomainEdit(name), AdGuardLogRuleRunning.Act)
        }
    }

    /** Removes the own rule that decides about the site. */
    fun removeRule() {
        val own = _state.value.options?.own ?: return
        change(AdGuardLogRuleDone.Removed, removeUserRuleCopies(own.stored), AdGuardLogRuleRunning.Remove)
    }

    /** What the "Create rule" dialog would store; a pure check, no request. */
    fun check(type: AdGuardRuleType, typed: String): AdGuardRuleInput = buildAdGuardRule(type, typed, _state.value.rules.orEmpty())

    /** The own unblocking rule under which a new rule would do nothing, for the dialog's hint. */
    fun winningRule(type: AdGuardRuleType, typed: String): String? =
        if (_state.value.rulesOn == false) null else ruleWinningOver(type, typed, _state.value.rules.orEmpty())

    fun create(type: AdGuardRuleType, typed: String): AdGuardRuleSubmit {
        if (_state.value.rules == null) return AdGuardRuleSubmit.Busy
        val rule = when (val input = check(type, typed)) {
            is AdGuardRuleInput.Invalid -> return AdGuardRuleSubmit.Invalid(input.error)
            is AdGuardRuleInput.Valid -> input.rule
        }
        val done = when (type) {
            AdGuardRuleType.BlockDomain -> AdGuardLogRuleDone.Blocked
            AdGuardRuleType.UnblockDomain -> AdGuardLogRuleDone.Unblocked
            AdGuardRuleType.Custom, AdGuardRuleType.Comment -> AdGuardLogRuleDone.CustomAdded
        }
        return if (change(done, addUserRule(rule))) AdGuardRuleSubmit.Sent else AdGuardRuleSubmit.Busy
    }

    /**
     * Whether [change] would block the address the app itself needs to reach AdGuard, or take away the rule that keeps it open, so that
     * the screen asks first (plan 2026-12-24-adguard-access, Task 5); `null`: nothing to ask. The app's own requests stand in this log,
     * one tap from "Block domain". Pure, made with the same edit the change would make.
     */
    fun risk(change: AdGuardLogRuleChange): AdGuardAccessRisk? {
        val rules = _state.value.rules ?: return null
        val on = _state.value.rulesOn ?: true
        val options = _state.value.options
        val after = when (change) {
            AdGuardLogRuleChange.Act -> options?.name?.let { name ->
                when (options.action) {
                    AdGuardLogRuleAction.Block -> blockDomainEdit(name)(rules)
                    AdGuardLogRuleAction.Unblock -> unblockDomainEdit(name)(rules)
                    null -> null
                }
            }
            AdGuardLogRuleChange.Remove -> options?.own?.let { removeUserRuleCopies(it.stored)(rules) }
            AdGuardLogRuleChange.Enable -> rules
            is AdGuardLogRuleChange.Create ->
                (check(change.type, change.typed) as? AdGuardRuleInput.Valid)?.let { addUserRule(it.rule)(rules) }
        } ?: return null
        return userRulesRisk(on, rules, on || change == AdGuardLogRuleChange.Enable, after, apiHost)
    }

    /** The same for [undo], which is asked about as every change. */
    fun undoRisk(): AdGuardAccessRisk? = undo?.risk

    /** Takes the last change back, on the server it was made on. */
    fun undo() {
        val last = undo ?: return
        if (_state.value.saving) return
        edit(last.target, AdGuardLogRuleDone.Undone, AdGuardLogRuleRunning.Other, undoUserRulesEdit(last.change))
    }

    /** "Enable" while the server's user rules are off; the details stay open and follow. */
    fun enableRules() {
        val to = target ?: return
        if (_state.value.saving) return
        _state.update { it.copy(running = AdGuardLogRuleRunning.Other, problem = null) }
        val begun = generation
        viewModelScope.launch {
            // Write and re-read under the server's lock, as every settings page does; the re-read wins (docs/API.md §3.5).
            val (written, reread) = writes.run(to.account, to.serverId) {
                val written = calls.write(to.account, to.serverId, AdGuardSettingRegistry.userRulesEnabled, true)
                written to calls.read(to.account, to.serverId)
            }
            if (begun != generation) return@launch
            val fresh = (reread as? ApiResult.Success)?.value
            _state.update { it.copy(running = null) }
            val stillOpen = target == to && _state.value.row != null
            if (stillOpen && fresh != null) show(fresh)
            val on = fresh?.userRules?.enabled ?: (written is ApiResult.Success)
            when {
                !on -> tell(written.settingsWriteError(), to)
                stillOpen && fresh == null -> load()
            }
        }
    }

    /** After the tab showed [shown]; a newer message stays. */
    fun consumeMessage(shown: AdGuardLogRuleMessage) = _state.update { if (it.message === shown) it.copy(message = null) else it }

    private fun change(
        done: AdGuardLogRuleDone,
        edit: (List<String>) -> List<String>?,
        running: AdGuardLogRuleRunning = AdGuardLogRuleRunning.Other,
    ): Boolean {
        val to = target ?: return false
        if (_state.value.saving) return false
        undo = null
        edit(to, done, running, edit)
        return true
    }

    private fun edit(to: Target, done: AdGuardLogRuleDone, running: AdGuardLogRuleRunning, edit: (List<String>) -> List<String>?) {
        val row = _state.value.row
        // The last message goes: its "Undo" belongs to an older change now.
        _state.update { it.copy(running = running, problem = null, message = null) }
        val begun = generation
        viewModelScope.launch {
            // `editList` applies the edit exactly once, to AdGuard's fresh list; what it did there is what undo takes back.
            var change: AdGuardUserRulesChange? = null
            var limit = AdGuardSettingWriteError.LimitReached
            var riskBack: AdGuardAccessRisk? = null
            val outcome = calls.editList(to.account, to.serverId, AdGuardSettingRegistry.userRules) { list ->
                edit(list)?.also {
                    change = userRulesChange(list, it)
                    limit = userRulesLimitError(list, it)
                    riskBack = userRulesRisk(true, it, true, list, apiHost)
                }
            }
            if (begun != generation) return@launch
            _state.update { it.copy(running = null) }
            // An undo that failed can be tried again; a failed change has nothing to undo.
            val canUndo = done == AdGuardLogRuleDone.Undone
            when (outcome) {
                is AdGuardListEdit.ReadFailed -> tell(outcome.result.settingsWriteError(), to, canUndo)
                AdGuardListEdit.ListUnknown -> tell(AdGuardSettingWriteError.Unknown, to, canUndo)
                is AdGuardListEdit.Refused -> {
                    tell(AdGuardSettingWriteError.ChangedElsewhere, to)
                    load()
                }
                is AdGuardListEdit.Unchanged -> if (done == AdGuardLogRuleDone.Undone) {
                    undo = null
                    _state.update { it.copy(message = AdGuardLogRuleMessage.Done(done, canUndo = false)) }
                } else {
                    if (_state.value.row != null) _state.update { it.copy(problem = AdGuardLogRuleProblem.AlreadyThere) }
                    load()
                }
                is AdGuardListEdit.Written -> if (outcome.applied) {
                    undo = change?.takeIf { done != AdGuardLogRuleDone.Undone }?.let { Undo(to, it, riskBack) }
                    val message = AdGuardLogRuleMessage.Done(done, canUndo = undo != null)
                    // Other details may be open by now: they stay, and their rules are read again, for they changed.
                    if (_state.value.row === row) close() else load()
                    _state.update { it.copy(message = message) }
                } else {
                    val error = outcome.write.settingsWriteError()
                    tell(if (error == AdGuardSettingWriteError.LimitReached) limit else error, to, canUndo)
                }
            }
        }
    }

    /** In the details the change was made from, or on the tab when they are closed. */
    private fun tell(error: AdGuardSettingWriteError, from: Target, canUndo: Boolean = false) = _state.update {
        if (it.row != null && target == from) {
            it.copy(problem = AdGuardLogRuleProblem.Failed(error))
        } else {
            it.copy(message = AdGuardLogRuleMessage.Failed(error, canUndo))
        }
    }

    private fun reset() {
        generation++
        loadJob?.cancel()
        target = null
        undo = null
        _state.value = AdGuardLogRuleUiState()
    }

    private fun Account?.inUse(): Target? =
        if (this == null || service != DnsService.ADGUARD || !signedIn) null else Target(id, profileId.orEmpty())

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardLogRuleViewModel needs the Application"
                }
                AdGuardLogRuleViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    writes = ApiClient.adGuardServerWrites,
                    isPublicSuffix = ::isPublicSuffix,
                )
            }
        }
    }
}
