package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardCategoryLink
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleAction
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleWarning
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleChange
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRuleSubmit

/**
 * What opens over the Logs tab for one request: its details, "Create rule", and the message once a change worked (plan
 * 2026-12-23-adguard-log-rules). The tab itself only says which row was tapped (`rules.open`).
 *
 * @param onOpenCategory shows this category on the Categories page, in Settings.
 */
@Composable
internal fun AdGuardLogRuleHost(
    rules: AdGuardLogRuleViewModel,
    names: AdGuardLogNames,
    account: Account?,
    snackbar: SnackbarHostState,
    onOpenCategory: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val openCategory by rememberUpdatedState(onOpenCategory)
    val state by rules.state.collectAsState()
    var creating by rememberSaveable { mutableStateOf(false) }
    // A change that could cut the app off from AdGuard, waiting for an answer.
    var asking by remember { mutableStateOf<Pair<AdGuardAccessRisk, () -> Unit>?>(null) }
    fun request(change: AdGuardLogRuleChange, make: () -> Unit) {
        val risk = rules.risk(change)
        if (risk == null) make() else asking = risk to make
    }
    AdGuardLogDetailsSheet(
        state = state,
        names = names,
        account = account,
        actions = remember(rules) {
            AdGuardLogRuleActions(
                onAct = { request(AdGuardLogRuleChange.Act, rules::act) },
                onRemove = { request(AdGuardLogRuleChange.Remove, rules::removeRule) },
                onCreate = { creating = true },
                onEnable = { request(AdGuardLogRuleChange.Enable, rules::enableRules) },
                onRetry = rules::retry,
                onReport = uriHandler::openUri,
                onCategory = { link ->
                    rules.close()
                    when (link) {
                        is AdGuardCategoryLink.InApp -> openCategory(link.category)
                        is AdGuardCategoryLink.Website ->
                            uriHandler.openUri(adGuardServerSettingsUrl("parental/categories", link.serverId, category = link.category))
                    }
                },
            )
        },
        onDismiss = rules::close,
    )
    if (creating) CreateRule(state, rules, onDismiss = { creating = false })
    asking?.let { (risk, make) ->
        // The details it was about are gone (closed, or another account): so is the question.
        if (state.row == null) LaunchedEffect(Unit) { asking = null } else LockoutQuestion(risk, state, onDismiss = { asking = null }, make)
    }
    // Not while details are open (another row's, opened while the change ran): the sheet would cover it until it is over.
    var undoing by remember { mutableStateOf<AdGuardAccessRisk?>(null) }
    RuleMessage(state.message.takeIf { state.row == null }, snackbar, onShown = rules::consumeMessage) {
        val risk = rules.undoRisk()
        if (risk == null) rules.undo() else undoing = risk
    }
    undoing?.let { risk -> LockoutQuestion(risk, state, onDismiss = { undoing = null }, make = rules::undo) }
}

/** The website's "Create user rule", over the details. It closes with them. */
@Composable
private fun CreateRule(state: AdGuardLogRuleUiState, rules: AdGuardLogRuleViewModel, onDismiss: () -> Unit) {
    val options = state.options
    if (options?.name == null) {
        // The details are gone (another account, or Android ended the app meanwhile): so is the dialog.
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val unblockWarning = options.warning?.let { stringResource(it.text()) }
    // The unblocking rule typed for a dangerous site, until the question about it is answered.
    var asking by remember { mutableStateOf<String?>(null) }
    // The rule typed that would cut the app off from AdGuard, likewise. A new rule never takes the exception away.
    var cuttingOff by remember { mutableStateOf<Pair<AdGuardRuleType, String>?>(null) }
    AdGuardUserRuleDialog(
        editing = null,
        busy = state.saving,
        check = rules::check,
        onSubmit = { type, text ->
            when {
                type == AdGuardRuleType.UnblockDomain && options.warning == AdGuardLogRuleWarning.Dangerous -> {
                    asking = text.trim()
                    AdGuardRuleSubmit.Busy // stays open under the question
                }
                rules.risk(AdGuardLogRuleChange.Create(type, text)) != null -> {
                    cuttingOff = type to text
                    AdGuardRuleSubmit.Busy
                }
                else -> rules.create(type, text)
            }
        },
        onDismiss = onDismiss,
        from = AdGuardRuleStart(
            type = if (options.action == AdGuardLogRuleAction.Unblock) AdGuardRuleType.UnblockDomain else AdGuardRuleType.BlockDomain,
            levels = state.levels,
            note = { type, text ->
                when (type) {
                    AdGuardRuleType.UnblockDomain -> unblockWarning
                    else -> rules.winningRule(type, text)?.let { stringResource(R.string.adguard_log_rule_loses, it) }
                }
            },
        ),
    )
    asking?.let { name ->
        UnblockDangerousDialog(
            name = name,
            onConfirm = {
                asking = null
                if (rules.create(AdGuardRuleType.UnblockDomain, name) == AdGuardRuleSubmit.Sent) onDismiss()
            },
            onDismiss = { asking = null },
        )
    }
    cuttingOff?.let { (type, text) ->
        LockoutQuestion(AdGuardAccessRisk.AdGuardItself, state, onDismiss = { cuttingOff = null }) {
            if (rules.create(type, text) == AdGuardRuleSubmit.Sent) onDismiss()
        }
    }
}

/** "Cut DNS Hub off from AdGuard?", as on the Access page; [make] is what the user asked for. */
@Composable
private fun LockoutQuestion(risk: AdGuardAccessRisk, state: AdGuardLogRuleUiState, onDismiss: () -> Unit, make: () -> Unit) = AdGuardLockoutDialog(
    risk = risk,
    busy = state.saving,
    onConfirm = {
        onDismiss()
        make()
    },
    onDismiss = onDismiss,
)

/** What became of a change, with "Undo". It is on the tab, because the details close once a change worked. */
@Composable
private fun RuleMessage(
    message: AdGuardLogRuleMessage?,
    host: SnackbarHostState,
    onShown: (AdGuardLogRuleMessage) -> Unit,
    onUndo: () -> Unit,
) {
    val text = message?.let { logRuleMessageText(it) }
    val undo = stringResource(R.string.adguard_log_rule_undo)
    LaunchedEffect(message) {
        if (message == null || text == null) return@LaunchedEffect
        val canUndo = when (message) {
            is AdGuardLogRuleMessage.Done -> message.canUndo
            is AdGuardLogRuleMessage.Failed -> message.canUndo
        }
        // Long, and longer still when the user's accessibility settings ask for it.
        val result = host.showSnackbar(text, undo.takeIf { canUndo }, duration = SnackbarDuration.Long)
        // Only once it was really over: after a rotation or other details it is shown again, with its "Undo".
        onShown(message)
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}
