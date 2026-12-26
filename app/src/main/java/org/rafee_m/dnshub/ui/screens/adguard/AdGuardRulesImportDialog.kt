package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImport
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode
import org.rafee_m.dnshub.domain.adguard.adGuardRuleLines
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardImportQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

/**
 * The question before an import (plan 2026-12-26-adguard-rules-import-export, RI1). The website asks "add or replace?" before it
 * knows the file; here the file is chosen first, so both answers say what they would do.
 *
 * @param busy a change of this page is running.
 * @param error why the import that was confirmed didn't happen.
 * @param onEditor opens the rules as they would be in the editor, when they are too many (RI2).
 */
@Composable
internal fun AdGuardRulesImportDialog(
    question: AdGuardImportQuestion,
    busy: Boolean,
    error: AdGuardSettingWriteError?,
    onImport: (AdGuardRuleImportMode) -> Unit,
    onEditor: (AdGuardRuleImportMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(AdGuardRuleImportMode.Add) }
    val import = question.of(mode)
    val tooMany = question.tooMany(mode).toInt()
    FormDialog(
        title = stringResource(R.string.adguard_rules_import_title),
        confirmLabel = stringResource(
            when (mode) {
                AdGuardRuleImportMode.Add -> R.string.add
                AdGuardRuleImportMode.Replace -> R.string.adguard_rules_import_replace_confirm
            },
        ),
        submitting = busy,
        confirmEnabled = question.possible(mode),
        errorMessage = error?.let { adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(it)) },
        onConfirm = { onImport(mode) },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (question.current.isEmpty()) {
                Text(newText(import))
            } else {
                Column(Modifier.selectableGroup()) {
                    AdGuardRadioRows(
                        options = listOf(
                            AdGuardChoice(AdGuardRuleImportMode.Add, stringResource(R.string.adguard_rules_import_add), effectText(question.add)),
                            AdGuardChoice(AdGuardRuleImportMode.Replace, stringResource(R.string.adguard_rules_import_replace), effectText(question.replace)),
                        ),
                        selected = mode,
                        enabled = !busy,
                        onSelect = { mode = it },
                    )
                }
            }
            if (tooMany > 0) {
                Text(countText(R.plurals.adguard_rules_import_too_many, tooMany), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { onEditor(mode) }) { Text(stringResource(R.string.adguard_rules_open_editor)) }
            } else {
                question.usageAfter(mode)?.takeIf { question.possible(mode) }?.let { usage ->
                    val number = remember { NumberFormat.getIntegerInstance() }
                    Note(stringResource(R.string.adguard_rules_import_after, number.format(usage.used), number.format(usage.limit)))
                }
            }
            if (import.unblocking > 0) Note(countText(R.plurals.adguard_rules_import_unblocks, import.unblocking))
            if (question.lines.freedComments > 0) Note(countText(R.plurals.adguard_rules_import_freed, question.lines.freedComments))
            if (question.lines.problems.isNotEmpty()) {
                Note(stringResource(R.string.adguard_rules_import_left_out, lineProblemsText(question.lines.problems)), MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Note(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)

/** "New: 12 rules, 3 comments", or that there is nothing new. */
@Composable
private fun newText(import: AdGuardRuleImport): String {
    val parts = listOfNotNull(
        import.addedRules.takeIf { it > 0 }?.let { countText(R.plurals.adguard_rules_n_rules, it) },
        import.addedComments.takeIf { it > 0 }?.let { countText(R.plurals.adguard_rules_n_comments, it) },
    )
    return if (parts.isEmpty()) stringResource(R.string.adguard_rules_import_nothing_new) else stringResource(R.string.adguard_rules_import_new, parts.joinToString(", "))
}

/** What one of the two answers does, under its name. */
@Composable
private fun effectText(import: AdGuardRuleImport): String {
    if (!import.changes && import.after.size == import.alreadyThere) return stringResource(R.string.adguard_rules_import_same)
    return listOfNotNull(
        newText(import),
        import.alreadyThere.takeIf { it > 0 }?.let { countText(R.plurals.adguard_rules_import_there, it) },
        import.removed.takeIf { it > 0 }?.let { countText(R.plurals.adguard_rules_import_removed, it) },
    ).joinToString("\n")
}

// --- Previews (not seen on a phone) ---

private val previewOwn = listOf("||ads.example^", "! my note", "@@||good.example^")

private fun previewQuestion(text: String, own: List<String> = previewOwn, used: Long = 60) =
    AdGuardImportQuestion(adGuardRuleLines(text, freeComments = true), own, AdGuardRulesUsage(AdGuardUsage(used, 100), servers = 2))

private const val PREVIEW_FILE = "# hosts\n0.0.0.0 a.example\n||ads.example^\n@@||shop.example^\n||straße.example^\n||b.example^"

@Composable
private fun PreviewImport(question: AdGuardImportQuestion, error: AdGuardSettingWriteError? = null) = AdnsTheme {
    AdGuardRulesImportDialog(question, busy = false, error = error, onImport = {}, onEditor = {}, onDismiss = {})
}

@Preview(name = "AdGuard rules import · light")
@Preview(name = "AdGuard rules import · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard rules import · 200 % font", fontScale = 2f)
@Composable
private fun ImportPreview() = PreviewImport(previewQuestion(PREVIEW_FILE))

@Preview(name = "AdGuard rules import · too many · light")
@Preview(name = "AdGuard rules import · too many · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ImportTooManyPreview() = PreviewImport(previewQuestion((1..50).joinToString("\n") { "||n$it.example^" }))

@Preview(name = "AdGuard rules import · no rules yet")
@Composable
private fun ImportFirstPreview() = PreviewImport(previewQuestion(PREVIEW_FILE, own = emptyList(), used = 0))

@Preview(name = "AdGuard rules import · nothing new, refused")
@Composable
private fun ImportSamePreview() = PreviewImport(previewQuestion("||ads.example^"), AdGuardSettingWriteError.ChangedElsewhere)
