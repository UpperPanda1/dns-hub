package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleKind
import org.rafee_m.dnshub.domain.adguard.AdGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.adGuardRulesText
import org.rafee_m.dnshub.domain.adguard.adGuardUserRuleRow
import org.rafee_m.dnshub.domain.adguard.editText
import org.rafee_m.dnshub.domain.adguard.editType
import org.rafee_m.dnshub.domain.adguard.ruleText
import org.rafee_m.dnshub.domain.adguard.rulesCountedElsewhere
import org.rafee_m.dnshub.domain.adguard.rulesFileName
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRuleSubmit
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardUserRuleChange
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardUserRulesUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardUserRulesViewModel

/**
 * Settings → User rules: the website's *User rules* page for the AdGuard server being configured (screens design §7.8,
 * revised 2026-12-18; plan 2026-12-18-adguard-user-rules, Task 5).
 *
 * The page switch, the account's rule counter, then the rules in AdGuard's order, each labelled as the website labels
 * it. Tap a rule to edit it; its switch turns it off the way the website does (`!rule…`); the bin deletes it after a
 * confirmation. "Add new rule" opens the dialog. While a change runs, every control waits; the list then shows what
 * AdGuard stores, and a change that didn't happen leaves a message.
 */
@Composable
fun AdGuardUserRulesScreen(onBack: () -> Unit, onOpenEditor: () -> Unit, onCheckDomain: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val uriHandler = LocalUriHandler.current
    val viewModel: AdGuardUserRulesViewModel = viewModel(key = "adguard-user-rules", factory = AdGuardUserRulesViewModel.factory)
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.open() }

    AdGuardSettingsNoticeEffect(state.page.notice, snackbarHostState, viewModel::consumeNotice)

    val noFileApp = { viewModel.bulk.say(AdGuardRulesMessage.NoFileApp) }
    val import = rememberRulesFilePicker(viewModel.bulk::fileChosen, noFileApp)
    val export = rememberRulesFileSaver(
        name = rulesFileName(state.page.serverName.orEmpty()),
        onPlace = { viewModel.bulk.export(it, viewModel.rulesText()) },
        onNoApp = noFileApp,
    )

    // Which dialog is open: plain `remember`, so rotation keeps it only while the composition lives (as the other
    // AdGuard pages do); `stored` names the rule, so a list that changed meanwhile can't send the change elsewhere.
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AdGuardUserRuleRow?>(null) }
    var deleting by remember { mutableStateOf<AdGuardUserRuleRow?>(null) }

    // A change that could cut the app off from AdGuard, waiting for an answer; it runs over the dialog it came from.
    var asking by remember { mutableStateOf<Pair<AdGuardAccessRisk, () -> Unit>?>(null) }
    var askingToRemove by remember { mutableStateOf<String?>(null) }
    fun ask(risk: AdGuardAccessRisk?, make: () -> Unit) = if (risk == null) make() else asking = risk to make
    fun request(change: AdGuardUserRuleChange, make: () -> Unit) = ask(viewModel.risk(change), make)

    AdGuardRulesMessages(state.bulk.message, snackbarHostState, viewModel.bulk::consumeMessage) {
        ask(viewModel.undoRisk(), viewModel.bulk::undo)
    }

    /** For the dialog: "Busy" keeps it open under the question; the answer "yes" saves and closes it. */
    fun submit(change: AdGuardUserRuleChange.Save, close: () -> Unit, save: () -> AdGuardRuleSubmit): AdGuardRuleSubmit {
        val risk = viewModel.risk(change) ?: return save()
        asking = risk to { if (save() == AdGuardRuleSubmit.Sent) close() }
        return AdGuardRuleSubmit.Busy
    }

    AdGuardUserRulesContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onEnabledChange = { on -> request(AdGuardUserRuleChange.Enable(on)) { viewModel.setEnabled(on) } },
        onAdd = { adding = true },
        onOpenEditor = { if (viewModel.editor.open()) onOpenEditor() },
        onCheckDomain = {
            val account = state.page.account
            if (account?.hasAdGuardWebApi == true) {
                onCheckDomain()
            } else {
                account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("userrules", it)) }
            }
        },
        onImport = import,
        onExport = export,
        onEdit = { editing = it },
        onRuleOnChange = { row, on -> request(AdGuardUserRuleChange.SetOn(row.stored, on)) { viewModel.setOn(row.stored, on) } },
        onDelete = { row ->
            // One question is enough: the one about the app replaces the ordinary confirmation.
            val risk = viewModel.risk(AdGuardUserRuleChange.Delete(row.stored))
            if (risk != null) {
                askingToRemove = row.stored
                asking = risk to { viewModel.delete(row.stored) }
            } else {
                deleting = row
            }
        },
        snackbarHostState = snackbarHostState,
    )

    val busy = state.page.saving != null
    if (adding) {
        AdGuardUserRuleDialog(
            editing = null,
            busy = busy,
            check = { type, text -> viewModel.check(type, text) },
            onSubmit = { type, text -> submit(AdGuardUserRuleChange.Save(type, text), { adding = false }) { viewModel.add(type, text) } },
            onDismiss = { adding = false },
        )
    }
    editing?.let { row ->
        AdGuardUserRuleDialog(
            editing = row.editType() to row.editText(),
            busy = busy,
            check = { type, text -> viewModel.check(type, text, replacing = row.stored) },
            onSubmit = { type, text ->
                submit(AdGuardUserRuleChange.Save(type, text, replacing = row.stored), { editing = null }) { viewModel.edit(row.stored, type, text) }
            },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { row ->
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_user_rules_delete_title),
            body = row.ruleText(),
            confirmLabel = stringResource(R.string.adguard_user_rules_delete),
            confirmEnabled = !busy,
            onConfirm = { if (viewModel.delete(row.stored)) deleting = null },
            onDismiss = { deleting = null },
        )
    }
    state.question?.let { question ->
        AdGuardRulesImportDialog(
            question = question,
            busy = busy,
            error = state.bulk.importError,
            onImport = { mode ->
                request(AdGuardUserRuleChange.All(question.of(mode).after)) { viewModel.bulk.importRules(question, mode) }
            },
            onEditor = { mode ->
                if (viewModel.editor.open(adGuardRulesText(question.of(mode).after))) {
                    viewModel.bulk.closeImport()
                    onOpenEditor()
                }
            },
            onDismiss = viewModel.bulk::closeImport,
        )
    }
    asking?.let { (risk, make) ->
        AdGuardLockoutDialog(
            risk = risk,
            busy = busy,
            removed = askingToRemove,
            onConfirm = {
                asking = null
                askingToRemove = null
                make()
            },
            onDismiss = {
                asking = null
                askingToRemove = null
            },
        )
    }
}

@Composable
fun AdGuardUserRulesContent(
    state: AdGuardUserRulesUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onOpenEditor: () -> Unit,
    onCheckDomain: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onEdit: (AdGuardUserRuleRow) -> Unit,
    onRuleOnChange: (AdGuardUserRuleRow, Boolean) -> Unit,
    onDelete: (AdGuardUserRuleRow) -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    val page = state.page
    val canChange = page.loaded && page.saving == null && state.rows != null
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_user_rules_title),
        description = page.serverName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
        floatingActionButton = {
            if (page.loaded && state.rows != null) {
                ExtendedFloatingActionButton(
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.adguard_user_rules_add)) },
                    // Always opens: while a change runs, the dialog shows it and waits with its Add button.
                    onClick = onAdd,
                )
            }
        },
    ) {
        adGuardLoadStateItems(page, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (page.loaded) {
            userRulesItems(state, canChange, onEnabledChange, onCheckDomain, { AsText(state, canChange, onOpenEditor, onImport, onExport) }, onEdit, onRuleOnChange, onDelete)
        }
    }
}

private fun LazyListScope.userRulesItems(
    state: AdGuardUserRulesUiState,
    canChange: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onCheckDomain: () -> Unit,
    asText: @Composable () -> Unit,
    onEdit: (AdGuardUserRuleRow) -> Unit,
    onRuleOnChange: (AdGuardUserRuleRow, Boolean) -> Unit,
    onDelete: (AdGuardUserRuleRow) -> Unit,
) {
    val page = state.page
    val master = AdGuardSettingRegistry.userRulesEnabled
    val masterValue = page.values[master.id]
    item(key = "master") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.adguard_user_rules_title),
                description = stringResource(R.string.adguard_user_rules_description),
                checked = masterValue == true,
                enabled = page.saving == null && masterValue != null,
                saving = page.saving == master.id,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = onEnabledChange,
            )
        }
    }
    if (masterValue == false) {
        item(key = "off-hint") { AdGuardNoticeCard(stringResource(R.string.adguard_user_rules_off_hint), Icons.Filled.Info) }
    }
    state.usage?.let { usage ->
        item(key = "count") {
            val count = stringResource(R.string.adguard_user_rules_count, usage.rules.used, usage.rules.limit)
            val note = stringResource(R.string.adguard_user_rules_count_all_servers)
            val others = remember(usage, state.rows) {
                (usage.servers ?: 1) > 1 || rulesCountedElsewhere(usage.rules.used, state.rows?.map { it.stored })
            }
            AdGuardNoticeCard(if (others) "$count\n$note" else count, Icons.Filled.Info)
        }
    }
    // Beside the counter, as on the website. It needs no rules, so it is there even when they couldn't be read.
    item(key = "check") { CheckDomainRow(inApp = page.account?.hasAdGuardWebApi == true, onClick = onCheckDomain) }
    val rows = state.rows
    if (rows != null) item(key = "as-text") { asText() }
    when {
        rows == null -> item(key = "unknown") {
            AdGuardNoticeCard(stringResource(R.string.adguard_user_rules_unknown), Icons.Filled.ErrorOutline)
        }
        rows.isEmpty() -> item(key = "empty") {
            AdGuardNoticeCard(stringResource(R.string.adguard_user_rules_empty), Icons.Filled.Info)
        }
        else -> itemsIndexed(
            rows,
            // Rules may repeat (AdGuard keeps duplicates), so the position is part of the key.
            key = { index, row -> "$index\u0000${row.stored}" },
        ) { index, row ->
            Column(Modifier.padding(bottom = 4.dp)) {
                UserRuleRow(
                    row = row,
                    position = segmentPosition(index, rows.size),
                    enabled = canChange,
                    onEdit = { onEdit(row) },
                    onOnChange = { onRuleOnChange(row, it) },
                    onDelete = { onDelete(row) },
                )
            }
        }
    }
}

/** The way to "Check a domain". The official API has no such call, so with an API key it opens the website and says why. */
@Composable
private fun CheckDomainRow(inApp: Boolean, onClick: () -> Unit) = Column(Modifier.padding(bottom = 16.dp)) {
    ActionSettingRow(
        title = stringResource(R.string.adguard_check_title),
        description = stringResource(if (inApp) R.string.adguard_check_entry_description else R.string.adguard_check_entry_description_api_key),
        leading = { Icon(Icons.AutoMirrored.Filled.ManageSearch, contentDescription = null) },
        trailing = {
            Icon(if (inApp) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
        },
        onClick = onClick,
    )
}

/** The website's three buttons beside "Add new rule": all rules as text, from a file, into a file. */
@Composable
private fun AsText(state: AdGuardUserRulesUiState, canChange: Boolean, onOpenEditor: () -> Unit, onImport: () -> Unit, onExport: () -> Unit) {
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Not the "navigation" row: that one sets its text 4 dp further in, out of line with the two below.
        ActionSettingRow(
            title = stringResource(R.string.adguard_rules_open_editor),
            description = stringResource(R.string.adguard_rules_open_editor_desc),
            position = SegmentPosition.First,
            enabled = canChange,
            leading = { Icon(Icons.Filled.EditNote, contentDescription = null) },
            // It opens a page; Import and Export below don't.
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            onClick = onOpenEditor,
        )
        ActionSettingRow(
            title = stringResource(R.string.adguard_rules_import),
            description = stringResource(R.string.adguard_rules_import_desc),
            position = SegmentPosition.Middle,
            enabled = canChange && !state.bulk.reading,
            leading = { Icon(Icons.Filled.FileOpen, contentDescription = null) },
            onClick = onImport,
        )
        ActionSettingRow(
            title = stringResource(R.string.adguard_rules_export),
            description = stringResource(R.string.adguard_rules_export_desc),
            position = SegmentPosition.Last,
            // An old copy would be taken for a backup of today's rules.
            enabled = !state.rows.isNullOrEmpty() && !state.page.outdated && state.page.saving == null,
            leading = { Icon(Icons.Filled.SaveAlt, contentDescription = null) },
            onClick = onExport,
        )
    }
}

@Composable
private fun UserRuleRow(
    row: AdGuardUserRuleRow,
    position: SegmentPosition,
    enabled: Boolean,
    onEdit: () -> Unit,
    onOnChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val title = row.shown.ifBlank { row.stored }
    // The status is a word, never colour alone; "Off" is added for a rule switched off.
    val status = buildList {
        add(stringResource(row.kind.label()))
        if (!row.on) add(stringResource(R.string.adguard_user_rules_off))
    }.joinToString(" · ")
    val toggleLabel = stringResource(R.string.adguard_user_rules_toggle)
    ResourceSettingRow(
        title = title,
        description = status,
        position = position,
        enabled = enabled,
        leading = { Icon(row.kind.icon(), contentDescription = null) },
        titleContent = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.let {
                    if (row.kind == AdGuardRuleKind.Comment) it else it.copy(fontFamily = FontFamily.Monospace)
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Comments have no switch (a switched-off comment reads as a Custom rule, which has one).
                if (row.kind != AdGuardRuleKind.Comment) {
                    Switch(
                        checked = row.on,
                        enabled = enabled,
                        onCheckedChange = onOnChange,
                        // The switch announces on/off itself; the kind is in the row's description.
                        modifier = Modifier.semantics { contentDescription = "$toggleLabel $title" },
                    )
                }
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.adguard_user_rules_remove))
                }
            }
        },
        onClick = { if (enabled) onEdit() },
    )
}

private fun AdGuardRuleKind.label(): Int = when (this) {
    AdGuardRuleKind.Blocked -> R.string.adguard_user_rules_blocked
    AdGuardRuleKind.Unblocked -> R.string.adguard_user_rules_unblocked
    AdGuardRuleKind.Custom -> R.string.adguard_user_rules_custom
    AdGuardRuleKind.Comment -> R.string.adguard_user_rules_comment
}

private fun AdGuardRuleKind.icon(): ImageVector = when (this) {
    AdGuardRuleKind.Blocked -> Icons.Filled.Block
    AdGuardRuleKind.Unblocked -> Icons.Filled.CheckCircle
    AdGuardRuleKind.Custom -> Icons.Filled.Code
    AdGuardRuleKind.Comment -> Icons.AutoMirrored.Filled.Comment
}

// --- Previews (not seen on a phone; plan Task 5) ---

private val previewRules = listOf(
    "||ads.example^",
    "@@||good.example^",
    "! my note",
    "!rule||tracker.example^",
    "/^ad[0-9]+\\.example\\.org$/",
    "||x.example^\$important",
)

private fun previewState(rules: List<String>? = previewRules, enabled: Boolean = true) = AdGuardUserRulesUiState(
    page = AdGuardSettingsPageUiState(
        account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
        values = mapOf(AdGuardSettingRegistry.userRulesEnabled.id to enabled),
        settings = AdGuardServerSettingsSnapshot(
            userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = enabled, rules = rules),
        ),
        loaded = true,
    ),
    rows = rules?.map(::adGuardUserRuleRow),
    usage = AdGuardRulesUsage(AdGuardUsage(used = 7, limit = 100), servers = 2),
)

@Composable
private fun PreviewContent(state: AdGuardUserRulesUiState) = AdnsTheme {
    AdGuardUserRulesContent(
        state = state,
        onBack = {},
        onRefresh = {},
        onSignInAgain = {},
        onEnabledChange = {},
        onAdd = {},
        onOpenEditor = {},
        onCheckDomain = {},
        onImport = {},
        onExport = {},
        onEdit = {},
        onRuleOnChange = { _, _ -> },
        onDelete = {},
    )
}

@Preview(name = "AdGuard user rules · light", showBackground = true, heightDp = 1200)
@Preview(name = "AdGuard user rules · dark", showBackground = true, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardUserRulesPreview() = PreviewContent(previewState())

@Preview(name = "AdGuard user rules · off, empty · light", showBackground = true)
@Preview(name = "AdGuard user rules · off, empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardUserRulesEmptyPreview() = PreviewContent(previewState(rules = emptyList(), enabled = false))

@Preview(name = "AdGuard user rules · unknown list · light", showBackground = true)
@Preview(name = "AdGuard user rules · unknown list · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardUserRulesUnknownPreview() = PreviewContent(previewState(rules = null))

@Preview(name = "AdGuard user rules · saving · light", showBackground = true, heightDp = 1200)
@Preview(name = "AdGuard user rules · saving · dark", showBackground = true, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardUserRulesSavingPreview() = PreviewContent(
    previewState().let { it.copy(page = it.page.copy(saving = AdGuardSettingRegistry.userRules.id)) },
)

@Preview(name = "AdGuard user rules · offline · light", showBackground = true)
@Preview(name = "AdGuard user rules · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardUserRulesOfflinePreview() = PreviewContent(
    AdGuardUserRulesUiState(page = AdGuardSettingsPageUiState(account = previewState().page.account, error = AdGuardLoadError.Offline)),
)

@Preview(name = "AdGuard user rules · 200 % font", showBackground = true, heightDp = 1600, fontScale = 2f)
@Composable
private fun AdGuardUserRulesLargeFontPreview() = PreviewContent(previewState())
