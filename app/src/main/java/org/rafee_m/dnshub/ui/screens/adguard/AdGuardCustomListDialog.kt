package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import android.icu.text.NumberFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.adguard.ADGUARD_LIST_DESCRIPTION_MAX
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardListForm

/** What the dialog "Add custom blocklist" can do; production: `AdGuardCustomLists`. */
class AdGuardListFormActions(
    val onName: (String) -> Unit = {},
    val onUrl: (String) -> Unit = {},
    val onDescription: (String) -> Unit = {},
    val onWithLogin: (Boolean) -> Unit = {},
    val onUser: (String) -> Unit = {},
    val onPassword: (String) -> Unit = {},
    val onPreview: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * The website's "Add custom blocklist" (plan 2026-12-27-adguard-custom-blocklists, Task 4): first the fields, then what AdGuard found at the
 * address, so nobody adds a web page or somebody else's list. One dialog for both: *Back* returns to the fields as they were.
 *
 * Unlike the website it says above *Next* how many rules the plan still takes: a list that doesn't fit can be added and does nothing.
 */
@Composable
internal fun AdGuardCustomListDialog(form: AdGuardListForm, usage: AdGuardUsage?, actions: AdGuardListFormActions) {
    val preview = form.preview
    if (preview == null) {
        FormDialog(
            title = stringResource(R.string.adguard_blocklists_custom_add),
            confirmLabel = stringResource(R.string.next),
            // Not `submitting`: AdGuard may need long to fetch a list, and Cancel has to work meanwhile.
            confirmEnabled = form.canGoOn,
            onConfirm = actions.onPreview,
            onDismiss = actions.onClose,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { Fields(form, usage, actions) }
        }
    } else {
        FormDialog(
            title = stringResource(R.string.adguard_custom_list_preview),
            confirmLabel = stringResource(R.string.add),
            submitting = form.busy,
            confirmEnabled = form.canAdd,
            dismissLabel = Locales.getString("global", "back"),
            onConfirm = actions.onAdd,
            onDismiss = actions.onBack,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { Preview(form, preview) }
        }
    }
}

@Composable
private fun Fields(form: AdGuardListForm, usage: AdGuardUsage?, actions: AdGuardListFormActions) {
    val problem = form.problem?.let { stringResource(it.text) }
    ListField(form.name, actions.onName, R.string.adguard_custom_list_name, form.busy, capitalization = KeyboardCapitalization.Sentences)
    ListField(
        value = form.url,
        onChange = actions.onUrl,
        label = R.string.adguard_custom_list_url,
        busy = form.busy,
        type = KeyboardType.Uri,
        problem = problem.takeIf { form.problem?.atAddress == true },
    )
    ListField(
        value = form.description,
        onChange = actions.onDescription,
        label = R.string.adguard_custom_list_description,
        busy = form.busy,
        singleLine = false,
        capitalization = KeyboardCapitalization.Sentences,
        hint = "${form.description.length}/$ADGUARD_LIST_DESCRIPTION_MAX".takeIf { form.description.isNotEmpty() },
    )
    ToggleSettingRow(
        title = stringResource(R.string.adguard_custom_list_login),
        description = stringResource(R.string.adguard_custom_list_login_description),
        checked = form.withLogin,
        enabled = !form.busy,
        toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
        onCheckedChange = actions.onWithLogin,
    )
    if (form.withLogin) {
        ListField(form.user, actions.onUser, R.string.adguard_custom_list_user, form.busy)
        PasswordField(form, actions.onPassword)
    }
    // What isn't about the address: no answer, or something AdGuard gives no reason for.
    if (problem != null && form.problem?.atAddress == false) Problem(problem)
    if (usage != null) {
        val number = remember { NumberFormat.getIntegerInstance() }
        val room = (usage.limit - usage.used).coerceAtLeast(0)
        Text(
            text = stringResource(R.string.adguard_custom_list_room, number.format(room), number.format(usage.limit)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (form.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun Preview(form: AdGuardListForm, preview: AdGuardListPreview) {
    val problem = preview.problem ?: form.problem
    if (problem != null) Problem(stringResource(problem.text)) else Text(stringResource(R.string.adguard_custom_list_preview_description))
    Text(form.name.trim(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    if (preview.start.isNotBlank()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                text = preview.start,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(12.dp),
            )
        }
        if (!preview.complete) {
            Text(stringResource(R.string.adguard_custom_list_preview_beginning), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Problem(text: String) = Text(
    text = text,
    color = MaterialTheme.colorScheme.error,
    // It appears after an answer, away from where the finger is: TalkBack says it by itself.
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun ListField(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    busy: Boolean,
    type: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    problem: String? = null,
    hint: String? = null,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(stringResource(label)) },
    enabled = !busy,
    isError = problem != null,
    singleLine = singleLine,
    maxLines = if (singleLine) 1 else 4,
    keyboardOptions = KeyboardOptions(
        capitalization = capitalization,
        autoCorrectEnabled = capitalization != KeyboardCapitalization.None,
        keyboardType = type,
        imeAction = if (singleLine) ImeAction.Next else ImeAction.Default,
    ),
    shape = RoundedCornerShape(12.dp),
    supportingText = (problem ?: hint)?.let { { Text(it) } },
    // TalkBack reads the reason with the field, instead of the library's "Error: invalid input".
    modifier = Modifier.fillMaxWidth().semantics { if (problem != null) error(problem) },
)

@Composable
private fun PasswordField(form: AdGuardListForm, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = form.password,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.password)) },
        enabled = !form.busy,
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = stringResource(if (visible) R.string.hide_password else R.string.show_password),
                )
            }
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** AdGuard's own sentences where it has one. */
internal val AdGuardListProblem.text: Int
    @StringRes get() = when (this) {
        AdGuardListProblem.NotWeb -> R.string.adguard_custom_list_error_not_web
        AdGuardListProblem.HasLogin -> R.string.adguard_custom_list_error_login
        AdGuardListProblem.HasQuery -> R.string.adguard_custom_list_error_query
        AdGuardListProblem.AlreadyAdded -> R.string.adguard_custom_list_error_added
        AdGuardListProblem.NotFound -> R.string.adguard_custom_list_error_not_found
        AdGuardListProblem.NoAccess -> R.string.adguard_custom_list_error_no_access
        AdGuardListProblem.NotText -> R.string.adguard_custom_list_error_not_text
        AdGuardListProblem.NoRules -> R.string.adguard_custom_list_error_no_rules
        AdGuardListProblem.TooLarge -> R.string.adguard_custom_list_error_too_large
        AdGuardListProblem.TooMany -> R.string.adguard_custom_list_error_too_many
        AdGuardListProblem.NoAnswer -> R.string.adguard_custom_list_error_no_answer
        AdGuardListProblem.Unknown -> R.string.unknown_error
    }

// --- Previews ---

private val previewForm = AdGuardListForm(name = "Family list", url = "https://example.org/list.txt", description = "Kept by hand")

@Composable
private fun PreviewDialog(form: AdGuardListForm) = AdnsTheme { AdGuardCustomListDialog(form, AdGuardUsage(5, 100), AdGuardListFormActions()) }

@Preview(name = "Add custom blocklist · light", showBackground = true)
@Preview(name = "Add custom blocklist · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Add custom blocklist · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardCustomListFieldsPreview() = PreviewDialog(previewForm)

@Preview(name = "Add custom blocklist · login and a wrong address · light", showBackground = true, heightDp = 1000)
@Preview(name = "Add custom blocklist · login and a wrong address · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCustomListLoginPreview() =
    PreviewDialog(AdGuardListForm("Family list", "https://example.org/lst.txt", withLogin = true, user = "me", password = "example", problem = AdGuardListProblem.NoAccess))

private const val PREVIEW_START = "! Title: Family list\n! Kept by hand\n||ads.example^\n||tracker.example^"

@Preview(name = "Preview of a list · light", showBackground = true)
@Preview(name = "Preview of a list · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Preview of a list · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardCustomListPreviewPreview() =
    PreviewDialog(AdGuardListForm("Family list", "https://example.org/list.txt", preview = AdGuardListPreview(PREVIEW_START.padEnd(512))))

@Preview(name = "Preview of a web page · light", showBackground = true)
@Preview(name = "Preview of a web page · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCustomListNotTextPreview() = PreviewDialog(
    AdGuardListForm("Family list", "https://example.org/", preview = AdGuardListPreview("<!doctype html><html lang=en><head>", AdGuardListProblem.NotText)),
)
