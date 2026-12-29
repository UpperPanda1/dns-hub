package org.rafee_m.dnshub.ui.screens.adguard

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.PluralsRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleFile
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleLineProblem
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesDone
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesMessage

// What User rules and its editor share for files and messages (plan 2026-12-26-adguard-rules-import-export, Task 4); Server actions uses the
// two for files.

/** A hosts file has no ending, so Android calls it "octet-stream"; what isn't text after all is noticed when it is read. */
private val RULE_FILE_TYPES = arrayOf("text/*", "application/octet-stream")

/**
 * Opens Android's file picker; [onChosen] gets the file's address, `null` when the user went back. The picker is another app that
 * hands out this one file, so no permission is needed.
 * https://developer.android.com/training/data-storage/shared/documents-files#open-file
 */
@Composable
internal fun rememberRulesFilePicker(onChosen: (String?) -> Unit, onNoApp: () -> Unit): () -> Unit = rememberFilePicker(RULE_FILE_TYPES, onChosen, onNoApp)

/** The same for files of any [types]. */
@Composable
internal fun rememberFilePicker(types: Array<String>, onChosen: (String?) -> Unit, onNoApp: () -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { onChosen(it?.toString()) }
    return {
        try {
            picker.launch(types)
        } catch (_: ActivityNotFoundException) {
            onNoApp()
        }
    }
}

/** Opens Android's "Save as" with [name] filled in; [onPlace] gets the address of the new, empty file. */
@Composable
internal fun rememberRulesFileSaver(name: String, onPlace: (String?) -> Unit, onNoApp: () -> Unit): () -> Unit =
    rememberFileSaver("text/plain", name, onPlace, onNoApp)

/** The same for a file of any [type]. */
@Composable
internal fun rememberFileSaver(type: String, name: String, onPlace: (String?) -> Unit, onNoApp: () -> Unit): () -> Unit {
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type)) { onPlace(it?.toString()) }
    return {
        try {
            saver.launch(name)
        } catch (_: ActivityNotFoundException) {
            onNoApp()
        }
    }
}

/** Shows [message] in the page's snackbar, with "Undo" where there is a way back. */
@Composable
internal fun AdGuardRulesMessages(
    message: AdGuardRulesMessage?,
    host: SnackbarHostState,
    onShown: (AdGuardRulesMessage) -> Unit,
    onUndo: () -> Unit,
) {
    val text = message?.let { rulesMessageText(it) }
    val undo = stringResource(R.string.adguard_log_rule_undo)
    LaunchedEffect(message) {
        if (message == null || text == null) return@LaunchedEffect
        val canUndo = when (message) {
            is AdGuardRulesMessage.Done -> message.canUndo
            AdGuardRulesMessage.TextReplaced -> true
            AdGuardRulesMessage.Exported, AdGuardRulesMessage.NotExported, AdGuardRulesMessage.NoFileApp, is AdGuardRulesMessage.NoRules -> false
        }
        // Long, and longer still when the user's accessibility settings ask for it.
        val result = host.showSnackbar(text, undo.takeIf { canUndo }, duration = SnackbarDuration.Long)
        // Only once it was really over: after turning the phone it is shown again, with its "Undo".
        onShown(message)
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}

@Composable
private fun rulesMessageText(message: AdGuardRulesMessage): String = stringResource(
    when (message) {
        is AdGuardRulesMessage.Done -> when (message.what) {
            AdGuardRulesDone.Imported -> R.string.adguard_rules_done_imported
            AdGuardRulesDone.Replaced -> R.string.adguard_rules_done_replaced
            AdGuardRulesDone.Saved -> R.string.adguard_rules_done_saved
            AdGuardRulesDone.Deleted -> R.string.adguard_rules_done_deleted
            AdGuardRulesDone.Undone -> R.string.adguard_log_rule_done_undone
        }
        AdGuardRulesMessage.Exported -> R.string.adguard_rules_exported
        AdGuardRulesMessage.NotExported -> R.string.adguard_rules_not_exported
        AdGuardRulesMessage.NoFileApp -> R.string.adguard_rules_no_file_app
        AdGuardRulesMessage.TextReplaced -> R.string.adguard_rules_text_replaced
        is AdGuardRulesMessage.NoRules -> when (message.file) {
            AdGuardRuleFile.NotText -> R.string.adguard_rules_file_not_text
            AdGuardRuleFile.Empty -> R.string.adguard_rules_file_empty
            AdGuardRuleFile.TooBig -> R.string.adguard_rules_file_too_big
            is AdGuardRuleFile.Text, null -> R.string.adguard_rules_file_unreadable
        }
    },
)

/** A plural text with its number written the phone's way ("1,024"). */
@Composable
internal fun countText(@PluralsRes text: Int, count: Int): String {
    val number = remember { NumberFormat.getIntegerInstance() }
    return pluralStringResource(text, count, number.format(count))
}

private const val NAMED_LINES = 3

/** "line 3 (over 1,024 characters), line 9 (…) and 4 more lines". */
@Composable
internal fun lineProblemsText(problems: Map<Int, AdGuardRuleLineProblem>): String {
    val number = remember { NumberFormat.getIntegerInstance() }
    val named = problems.entries.sortedBy { it.key }.take(NAMED_LINES).map { (line, problem) ->
        stringResource(
            when (problem) {
                AdGuardRuleLineProblem.TooLong -> R.string.adguard_rules_line_too_long
                AdGuardRuleLineProblem.NoAsciiForm -> R.string.adguard_rules_line_name
            },
            number.format(line),
        )
    }.joinToString(", ")
    val more = problems.size - NAMED_LINES
    return if (more <= 0) named else named + " " + countText(R.plurals.adguard_rules_more_lines, more)
}
