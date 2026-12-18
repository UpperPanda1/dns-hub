package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInput
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInputError
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType
import org.rafee_m.dnshub.domain.adguard.buildAdGuardRule
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRuleSubmit

/**
 * The website's "Add user rule" / "Edit …" dialog (screens design §7.8; plan 2026-12-18, Task 5).
 *
 * Adding shows the website's four types; editing keeps the rule's type (so a comment can't silently become a rule) and
 * uses the website's three edit titles. What was typed is checked on every change by [check] (a pure function of the
 * ViewModel, no request); its error shows once something was typed, so the dialog never opens with an error. The
 * typed text lives in `remember`, not `rememberSaveable`: a dialog of this codebase isn't restored after the process is
 * killed either, and nothing here is worth more than retyping.
 *
 * @param editing `null` to add; otherwise the type and text the edited rule opens with.
 * @param busy another change of this page is running: the confirm button waits (Cancel still works).
 * @param onSubmit saves; the dialog closes on [AdGuardRuleSubmit.Sent] and shows the error on
 *   [AdGuardRuleSubmit.Invalid]. [AdGuardRuleSubmit.Busy] leaves it open (another change is running).
 */
@Composable
fun AdGuardUserRuleDialog(
    editing: Pair<AdGuardRuleType, String>?,
    busy: Boolean,
    check: (AdGuardRuleType, String) -> AdGuardRuleInput,
    onSubmit: (AdGuardRuleType, String) -> AdGuardRuleSubmit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(editing?.first ?: AdGuardRuleType.BlockDomain) }
    var text by remember { mutableStateOf(editing?.second.orEmpty()) }
    var submitError by remember { mutableStateOf<AdGuardRuleInputError?>(null) }
    val input = remember(type, text) { check(type, text) }
    val error = submitError ?: (input as? AdGuardRuleInput.Invalid)?.error?.takeIf { text.isNotBlank() }

    FormDialog(
        title = stringResource(
            when {
                editing == null -> R.string.adguard_user_rules_add_title
                type == AdGuardRuleType.Comment -> R.string.adguard_user_rules_edit_comment_title
                type == AdGuardRuleType.Custom -> R.string.adguard_user_rules_edit_custom_title
                else -> R.string.adguard_user_rules_edit_title
            },
        ),
        confirmLabel = stringResource(if (editing == null) R.string.add else R.string.save),
        // Not `submitting`: that would also lock Cancel while a change the user didn't start here runs.
        confirmEnabled = input is AdGuardRuleInput.Valid && !busy,
        onConfirm = {
            when (val result = onSubmit(type, text)) {
                AdGuardRuleSubmit.Sent -> onDismiss()
                AdGuardRuleSubmit.Busy -> Unit
                is AdGuardRuleSubmit.Invalid -> submitError = result.error
            }
        },
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; four types and the keyboard need it on small phones.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (editing == null) {
                Text(
                    text = stringResource(R.string.adguard_user_rules_type),
                    style = MaterialTheme.typography.settingsLabel,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() },
                )
                val types = AdGuardRuleType.entries
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    types.forEachIndexed { index, option ->
                        RadioSettingRow(
                            title = stringResource(option.label()),
                            selected = option == type,
                            position = segmentPosition(index, types.size),
                            radio = { selected, onClick -> RadioButton(selected = selected, onClick = onClick) },
                            onClick = {
                                type = option
                                submitError = null
                            },
                        )
                    }
                }
            }
            hintFor(type)?.let { hint ->
                Text(
                    text = stringResource(hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    submitError = null
                },
                label = { Text(stringResource(type.fieldLabel())) },
                isError = error != null,
                // One rule per entry: a line break is refused (AdGuardRuleInputError.LineBreak).
                singleLine = true,
                textStyle = if (type == AdGuardRuleType.Custom) {
                    MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = if (type == AdGuardRuleType.Comment) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                    autoCorrectEnabled = type == AdGuardRuleType.Comment,
                    keyboardType = if (type.isDomain()) KeyboardType.Uri else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                supportingText = error?.let { { Text(stringResource(it.message())) } },
            )
        }
    }
}

private fun AdGuardRuleType.isDomain() = this == AdGuardRuleType.BlockDomain || this == AdGuardRuleType.UnblockDomain

private fun AdGuardRuleType.label(): Int = when (this) {
    AdGuardRuleType.BlockDomain -> R.string.adguard_user_rules_type_block
    AdGuardRuleType.UnblockDomain -> R.string.adguard_user_rules_type_unblock
    AdGuardRuleType.Custom -> R.string.adguard_user_rules_type_custom
    AdGuardRuleType.Comment -> R.string.adguard_user_rules_type_comment
}

private fun AdGuardRuleType.fieldLabel(): Int = when (this) {
    AdGuardRuleType.BlockDomain, AdGuardRuleType.UnblockDomain -> R.string.adguard_user_rules_domain_label
    AdGuardRuleType.Custom -> R.string.adguard_user_rules_rule_label
    AdGuardRuleType.Comment -> R.string.adguard_user_rules_comment_label
}

/** The website's one-line explanation under the type, where it has one. */
private fun hintFor(type: AdGuardRuleType): Int? = when (type) {
    AdGuardRuleType.BlockDomain, AdGuardRuleType.UnblockDomain -> null
    AdGuardRuleType.Custom -> R.string.adguard_user_rules_rule_hint
    AdGuardRuleType.Comment -> R.string.adguard_user_rules_comment_hint
}

private fun AdGuardRuleInputError.message(): Int = when (this) {
    AdGuardRuleInputError.Empty -> R.string.adguard_user_rules_error_empty
    AdGuardRuleInputError.NotDomainOrIp -> R.string.adguard_user_rules_error_domain
    AdGuardRuleInputError.TooLong -> R.string.adguard_user_rules_error_too_long
    AdGuardRuleInputError.Duplicate -> R.string.adguard_user_rules_error_duplicate
    AdGuardRuleInputError.LineBreak -> R.string.adguard_user_rules_error_line_break
}

// --- Previews (not seen on a phone; plan Task 5) ---

private val previewCheck: (AdGuardRuleType, String) -> AdGuardRuleInput =
    { type, text -> buildAdGuardRule(type, text, listOf("||ads.example^")) }

@Preview(name = "Add user rule · light", showBackground = true)
@Preview(name = "Add user rule · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AddRulePreview() = AdnsTheme {
    AdGuardUserRuleDialog(editing = null, busy = false, check = previewCheck, onSubmit = { _, _ -> AdGuardRuleSubmit.Sent }, onDismiss = {})
}

@Preview(name = "Edit rule, duplicate · light", showBackground = true)
@Preview(name = "Edit rule, duplicate · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditDuplicatePreview() = AdnsTheme {
    AdGuardUserRuleDialog(
        editing = AdGuardRuleType.BlockDomain to "ads.example ",
        busy = false,
        check = { type, text -> buildAdGuardRule(type, text, listOf("||ads.example^", "||x^")) },
        onSubmit = { _, _ -> AdGuardRuleSubmit.Sent },
        onDismiss = {},
    )
}

@Preview(name = "Edit comment, another change running · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun EditCommentLargeFontPreview() = AdnsTheme {
    AdGuardUserRuleDialog(
        editing = AdGuardRuleType.Comment to "my note",
        busy = true,
        check = previewCheck,
        onSubmit = { _, _ -> AdGuardRuleSubmit.Sent },
        onDismiss = {},
    )
}
