package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessError
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessInput
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList
import org.rafee_m.dnshub.domain.adguard.adGuardAccessRow
import org.rafee_m.dnshub.domain.adguard.buildAccessEntries
import org.rafee_m.dnshub.domain.adguard.widerAccessEntry
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/**
 * Adds entries to [list], one per line as in the website's text fields, or edits the one stored as [editing] (plan
 * 2026-12-24-adguard-access, Task 4). Built like [AdGuardUserRuleDialog].
 *
 * What was typed is checked on every change by [check] (pure, no request). While it is right, the line under the field says
 * what the entry will cover, because `example.com` and `||example.com^` look alike and aren't; the wider form is one tap away.
 *
 * @param busy another change of this page is running: the confirm button waits.
 * @param room how many more entries the account's plan takes, `null` when that isn't known or doesn't matter. AdGuard would
 *   refuse the whole list and the dialog would be gone by then, with everything pasted.
 * @param onSubmit takes the entries to store. The caller closes the dialog, or leaves it open under a question.
 */
@Composable
internal fun AdGuardAccessDialog(
    list: AdGuardAccessList,
    editing: String?,
    busy: Boolean,
    check: (String) -> AdGuardAccessInput,
    onSubmit: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    room: Long? = null,
    initial: String = editing.orEmpty(),
) {
    var text by remember { mutableStateOf(initial) }
    val input = remember(text) { check(text) }
    val added = (input as? AdGuardAccessInput.Valid)?.entries.orEmpty().size - (if (editing == null) 0 else 1)
    val problem = when {
        input is AdGuardAccessInput.Invalid ->
            "${stringResource(R.string.adguard_access_invalid, input.value)}\n${stringResource(input.error.message())}"
        room != null && added > room -> pluralStringResource(R.plurals.adguard_access_room, room.toInt(), room.toInt())
        else -> null
    }
    val title = stringResource(list.title())
    val forDomains = list == AdGuardAccessList.DisallowedDomains
    FormDialog(
        title = if (editing == null) stringResource(R.string.adguard_access_add_to, title) else stringResource(R.string.adguard_access_edit),
        confirmLabel = stringResource(if (editing == null) R.string.add else R.string.save),
        confirmEnabled = input is AdGuardAccessInput.Valid && problem == null && !busy,
        onConfirm = { if (input is AdGuardAccessInput.Valid) onSubmit(input.entries) },
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; a pasted list and the keyboard need it on small phones.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // "… one per line": not while editing, that is one entry.
            if (editing == null) Hint(stringResource(if (forDomains) R.string.adguard_access_domains_hint else R.string.adguard_access_clients_hint))
            Hint(
                stringResource(
                    R.string.adguard_access_examples,
                    // Entries to type, the same in every language.
                    if (forDomains) "example.com, *.example.com, ||example.com^" else "1.1.1.1, AS1234, 192.168.0.0/24",
                ),
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(title) },
                isError = problem != null,
                singleLine = editing != null,
                minLines = if (editing == null) 3 else 1,
                maxLines = if (editing == null) 8 else 1,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = if (editing == null) KeyboardType.Text else KeyboardType.Uri,
                    // Adding: Enter starts the next entry.
                    imeAction = if (editing == null) ImeAction.Default else ImeAction.Done,
                ),
                shape = RoundedCornerShape(12.dp),
                // TalkBack reads the reason with the field, instead of the library's "Error: invalid input".
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).semantics { if (problem != null) error(problem) },
                supportingText = {
                    if (problem != null) {
                        Text(problem)
                    } else if (input is AdGuardAccessInput.Valid) {
                        Text(coverage(list, input.entries))
                    }
                },
            )
            val wider = (input as? AdGuardAccessInput.Valid)?.entries?.singleOrNull()?.takeIf { forDomains }?.let(::widerAccessEntry)
            if (wider != null) {
                TextButton(onClick = { text = wider }) { Text(stringResource(R.string.adguard_access_use_wider, wider)) }
            }
            if (list == AdGuardAccessList.DisallowedClients) Hint(stringResource(R.string.adguard_access_own_address))
        }
    }
}

@Composable
private fun Hint(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
)

/** What a single entry covers, or how many entries a list has (entries stored already aren't counted). */
@Composable
private fun coverage(list: AdGuardAccessList, entries: List<String>): String =
    entries.singleOrNull()?.let { stringResource(adGuardAccessRow(list, it).kind.label()) }
        ?: pluralStringResource(R.plurals.adguard_access_new_entries, entries.size, entries.size)

private fun AdGuardAccessError.message(): Int = when (this) {
    AdGuardAccessError.NotClient -> R.string.adguard_access_error_client
    AdGuardAccessError.StopsServer -> R.string.adguard_access_error_stops_server
    AdGuardAccessError.NotDomain -> R.string.adguard_access_error_domain
    AdGuardAccessError.WebAddress -> R.string.adguard_access_error_web_address
    AdGuardAccessError.NoEffect -> R.string.adguard_access_error_no_effect
    AdGuardAccessError.TooLong -> R.string.adguard_user_rules_error_too_long
    AdGuardAccessError.Duplicate -> R.string.adguard_access_error_duplicate
}

// --- Previews (not seen on a phone; plan Task 4) ---

@Composable
private fun PreviewDialog(list: AdGuardAccessList, text: String, editing: String? = null) = AdnsTheme {
    AdGuardAccessDialog(
        list = list,
        editing = editing,
        busy = false,
        check = { buildAccessEntries(list, it, listOf("AS1"), editing) },
        onSubmit = {},
        onDismiss = {},
        initial = text,
    )
}

@Preview(name = "AdGuard access, add clients · light", showBackground = true)
@Preview(name = "AdGuard access, add clients · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessAddClientsPreview() = PreviewDialog(AdGuardAccessList.DisallowedClients, "1234\n203.0.113.7")

@Preview(name = "AdGuard access, one domain · light", showBackground = true)
@Preview(name = "AdGuard access, one domain · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessEditDomainPreview() = PreviewDialog(AdGuardAccessList.DisallowedDomains, "example.com", editing = "example.com")

@Preview(name = "AdGuard access, wrong line · light", showBackground = true)
@Preview(name = "AdGuard access, wrong line · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessInvalidPreview() = PreviewDialog(AdGuardAccessList.DisallowedDomains, "example.com\nhttps://example.org/")
