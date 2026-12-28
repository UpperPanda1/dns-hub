package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.adGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.countedUserRules
import org.rafee_m.dnshub.domain.adguard.rulesFileName
import org.rafee_m.dnshub.ui.components.dialogs.BaseDialog
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenLayout
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesEditorState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardUserRuleChange
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardUserRulesViewModel
import org.rafee_m.dnshub.viewmodel.adguard.freeRulePlaces
import org.rafee_m.dnshub.viewmodel.adguard.ruleUsageWith
import org.rafee_m.dnshub.viewmodel.adguard.rulesOverLimit

/** AdGuard's article about the syntax of rules; opened in the browser. */
private const val RULE_SYNTAX_URL = "https://adguard-dns.io/kb/general/dns-filtering-syntax/"

/**
 * Settings → User rules → Open editor: the website's "User rules editor", all rules as one text (plan
 * 2026-12-26-adguard-rules-import-export, Task 5). It has a Save button although the other pages save at once: half a rule would
 * be in force while it is being typed.
 */
@Composable
fun AdGuardRulesEditorScreen(onClose: () -> Unit) {
    // The same ViewModel as the User rules page (same key), so both see the same rules, message and "Undo".
    val viewModel: AdGuardUserRulesViewModel = viewModel(key = "adguard-user-rules", factory = AdGuardUserRulesViewModel.factory)
    val state by viewModel.state.collectAsState()
    val open by viewModel.editor.state.collectAsState()
    val host = remember { SnackbarHostState() }
    // Saved, discarded, or the app was started again: the text is gone, so is the page.
    LaunchedEffect(open == null) { if (open == null) onClose() }
    val editor = open ?: return

    AdGuardSettingsNoticeEffect(state.page.notice, host, viewModel::consumeNotice)
    AdGuardRulesMessages(state.bulk.message, host, onShown = viewModel.bulk::consumeMessage) {
        // The only one with a way back here: opening the editor ends the "Undo" of changes made before.
        viewModel.editor.undoFile()
    }

    val noFileApp = { viewModel.bulk.say(AdGuardRulesMessage.NoFileApp) }
    val pick = rememberRulesFilePicker(viewModel.editor::fileChosen, noFileApp)
    // What is on the screen, not what was saved last: the website exports the old rules here.
    val save = rememberRulesFileSaver(
        name = rulesFileName(state.page.serverName.orEmpty()),
        onPlace = { viewModel.bulk.export(it, viewModel.editor.state.value?.text) },
        onNoApp = noFileApp,
    )

    ResizeForKeyboard()

    var asking by remember { mutableStateOf<AdGuardAccessRisk?>(null) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val leave = { if (editor.changed) discarding = true else viewModel.editor.close() }
    BackHandler(onBack = leave)

    AdGuardRulesEditorContent(
        editor = editor,
        usage = state.usage,
        saving = state.page.saving != null,
        onBack = leave,
        onType = viewModel.editor::type,
        onSave = {
            // A line that can't be stored: `rulesNow` has put it under the text.
            viewModel.editor.rulesNow()?.let { rules ->
                val risk = viewModel.risk(AdGuardUserRuleChange.All(rules))
                if (risk == null) viewModel.editor.save() else asking = risk
            }
        },
        onImport = pick,
        onExport = save,
        snackbarHostState = host,
    )

    if (discarding) {
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_rules_editor_discard_title),
            body = stringResource(R.string.adguard_rules_editor_discard_body),
            confirmLabel = stringResource(R.string.adguard_rules_editor_discard),
            onConfirm = {
                discarding = false
                viewModel.editor.close()
            },
            onDismiss = { discarding = false },
        )
    }
    if (editor.conflict != null) ConflictDialog(editor.text, onLoadAgain = viewModel.editor::loadAgain, onDismiss = viewModel.editor::keepText)
    asking?.let { risk ->
        AdGuardLockoutDialog(
            risk = risk,
            busy = state.page.saving != null,
            onConfirm = {
                asking = null
                viewModel.editor.save()
            },
            onDismiss = { asking = null },
        )
    }
}

/**
 * While the editor is open, the keyboard takes its room from the page. Android otherwise may push the whole page up, and Save or
 * the title with it. Only here: the other pages of this activity are used to the way it is.
 * https://developer.android.com/develop/ui/compose/system/keyboard-animations
 */
@Suppress("DEPRECATION") // Deprecated for views; for Compose's imePadding it is still what Android's guide asks for.
@Composable
private fun ResizeForKeyboard() {
    val context = LocalContext.current
    val window = (context as? Activity)?.window ?: return
    DisposableEffect(window) {
        val before = window.attributes.softInputMode
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(before) }
    }
}

/** More than this may not fit into Android's clipboard, and the app would crash; *Export* still takes it. */
private const val CLIPBOARD_MAX = 100_000

/** The rules changed elsewhere since the editor opened (RI4): nothing was saved, and the text isn't lost. */
@Composable
private fun ConflictDialog(text: String, onLoadAgain: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    BaseDialog(
        title = stringResource(R.string.adguard_rules_editor_conflict_title),
        confirmLabel = stringResource(R.string.adguard_rules_editor_load_again),
        destructive = true,
        onConfirm = onLoadAgain,
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.adguard_rules_editor_conflict_body))
            if (text.length <= CLIPBOARD_MAX) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text(stringResource(R.string.adguard_rules_editor_copy)) }
            }
        }
    }
}

@Composable
internal fun AdGuardRulesEditorContent(
    editor: AdGuardRulesEditorState,
    usage: AdGuardRulesUsage?,
    saving: Boolean,
    onBack: () -> Unit,
    onType: (String, Int) -> Unit,
    onSave: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    var wrap by rememberSaveable { mutableStateOf(true) }
    var examples by rememberSaveable { mutableStateOf(false) }
    val tooMany = editor.check?.let { rulesOverLimit(it.rules, freeRulePlaces(usage, editor.base)) } ?: 0
    val canSave = !saving && tooMany == 0L && editor.check?.problems.isNullOrEmpty()

    SettingsScreenLayout(
        title = stringResource(R.string.adguard_rules_editor_title),
        onBack = onBack,
        showAppBarTitle = true,
    ) { padding: PaddingValues ->
        // Another text put there by the app (a file, "Load again") starts a new field.
        key(editor.revision) {
            // Only the place of the cursor is saved for turning the phone; the text is in the ViewModel.
            var cursor by rememberSaveable { mutableIntStateOf(0) }
            val field = remember { TextFieldState(editor.text, TextRange(cursor.coerceAtMost(editor.text.length))) }
            LaunchedEffect(field) {
                launch { snapshotFlow { field.selection.end }.collect { cursor = it } }
                snapshotFlow { field.text.toString() }.collect { onType(it, editor.revision) }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .onPreviewKeyEvent { event ->
                        // The website saves with Ctrl+S too.
                        val saves = event.isCtrlPressed && event.key == Key.S
                        if (saves && event.type == KeyEventType.KeyDown && canSave) onSave()
                        saves
                    },
            ) {
                Box(Modifier.weight(1f)) {
                    AdGuardRulesTextField(
                        state = field,
                        wrap = wrap,
                        readOnly = saving,
                        problems = editor.check?.problems?.keys.orEmpty(),
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Over the text and not at the bottom of the page, where it would cover Save.
                    snackbarHostState?.let { SnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
                }
                EditorStatus(editor, usage, tooMany.toInt(), saving) { line -> field.select(line) }
                EditorButtons(wrap, { wrap = it }, canSave, saving, onSave, onImport, onExport, onExamples = { examples = true })
            }
        }
    }
    if (examples) AdGuardRuleExamplesDialog(onDismiss = { examples = false })
}

/** Marks [line] (from 1) in the text; the field scrolls there by itself. */
private fun TextFieldState.select(line: Int) = edit {
    val all = asCharSequence()
    var start = 0
    repeat(line - 1) { start = all.indexOf('\n', start) + 1 }
    val end = all.indexOf('\n', start).let { if (it < 0) length else it }
    selection = TextRange(start, end)
}

/** What the text holds, or what keeps it from being saved; read out by TalkBack when it changes. */
@Composable
private fun EditorStatus(editor: AdGuardRulesEditorState, usage: AdGuardRulesUsage?, tooMany: Int, saving: Boolean, onShowLine: (Int) -> Unit) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val check = editor.check
    val problem = check?.problems?.keys?.minOrNull()
    val counter = check?.let { ruleUsageWith(it.rules, editor.base, usage) }
    val text = when {
        saving -> stringResource(R.string.adguard_rules_editor_saving)
        check == null -> ""
        problem != null -> stringResource(R.string.adguard_rules_editor_problem, lineProblemsText(check.problems))
        tooMany > 0 -> countText(R.plurals.adguard_rules_editor_too_many, tooMany)
        counter != null -> stringResource(R.string.adguard_user_rules_count, counter.used, counter.limit)
        else -> countText(R.plurals.adguard_rules_n_rules, countedUserRules(check.rules))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (problem != null || tooMany > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (problem != null && !saving) {
            TextButton(onClick = { onShowLine(problem) }) { Text(stringResource(R.string.adguard_rules_editor_show_line)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorButtons(
    wrap: Boolean,
    onWrap: (Boolean) -> Unit,
    canSave: Boolean,
    saving: Boolean,
    onSave: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onExamples: () -> Unit,
) = FlowRow(
    Modifier.fillMaxWidth().padding(bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
) {
    Button(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.save)) }
    TextButton(onClick = onImport, enabled = !saving) { Text(stringResource(R.string.adguard_rules_import)) }
    TextButton(onClick = onExport) { Text(stringResource(R.string.adguard_rules_export)) }
    IconToggleButton(checked = wrap, onCheckedChange = onWrap) {
        Icon(Icons.AutoMirrored.Filled.WrapText, contentDescription = stringResource(R.string.adguard_rules_editor_wrap))
    }
    IconButton(onClick = onExamples) {
        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = stringResource(R.string.adguard_rules_examples_open))
    }
}

/** The website's "Examples", with what was measured where its text is wrong (docs/API.md §3.5). */
@Composable
private fun AdGuardRuleExamplesDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    BaseDialog(
        title = stringResource(R.string.adguard_rules_examples_title),
        confirmLabel = stringResource(R.string.adguard_rules_examples_more),
        destructive = false,
        onConfirm = {
            onDismiss()
            uriHandler.openUri(RULE_SYNTAX_URL)
        },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((rule, meaning) in listOf(
                "||example.org^" to R.string.adguard_rules_example_block,
                "@@||example.org^" to R.string.adguard_rules_example_unblock,
                "0.0.0.0 example.org" to R.string.adguard_rules_example_address,
                "/REGEX/" to R.string.adguard_rules_example_pattern,
                "! …" to R.string.adguard_rules_example_comment,
                "!rule||example.org^" to R.string.adguard_rules_example_off,
            )) {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(rule, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                    Text(stringResource(meaning), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// --- Previews (not seen on a phone) ---

private const val PREVIEW_TEXT = "! my notes\n||ads.example^\n@@||good.example^\n!rule||tracker.example^\n" +
    "||a-very-long-name-that-does-not-fit-into-one-line.subdomain.example.org^\$dnstype=AAAA,important\n/^ad[0-9]+\\.example\\.org$/"

@Composable
private fun PreviewEditor(text: String = PREVIEW_TEXT, used: Long = 60, saving: Boolean = false) = AdnsTheme {
    AdGuardRulesEditorContent(
        editor = AdGuardRulesEditorState(text, revision = 1, base = listOf("||ads.example^"), check = adGuardRuleLines(text, freeComments = false)),
        usage = AdGuardRulesUsage(AdGuardUsage(used, 100), servers = 1),
        saving = saving,
        onBack = {},
        onType = { _, _ -> },
        onSave = {},
        onImport = {},
        onExport = {},
    )
}

@Preview(name = "AdGuard rules editor · light", showBackground = true, heightDp = 640)
@Preview(name = "AdGuard rules editor · dark", showBackground = true, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard rules editor · 200 % font", showBackground = true, heightDp = 640, fontScale = 2f)
@Composable
private fun EditorPreview() = PreviewEditor()

@Preview(name = "AdGuard rules editor · too many", showBackground = true, heightDp = 640)
@Composable
private fun EditorTooManyPreview() = PreviewEditor(used = 100)

@Preview(name = "AdGuard rules editor · a line that can't be saved", showBackground = true, heightDp = 640)
@Composable
private fun EditorProblemPreview() = PreviewEditor(text = "$PREVIEW_TEXT\n||straße.example^")

@Preview(name = "AdGuard rules editor · examples · light")
@Preview(name = "AdGuard rules editor · examples · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExamplesPreview() = AdnsTheme { AdGuardRuleExamplesDialog(onDismiss = {}) }

@Preview(name = "AdGuard rules editor · changed elsewhere")
@Composable
private fun ConflictPreview() = AdnsTheme { ConflictDialog("", onLoadAgain = {}, onDismiss = {}) }
