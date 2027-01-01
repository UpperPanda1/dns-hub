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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlockingMode
import org.rafee_m.dnshub.domain.adguard.AdGuardAnswerInput
import org.rafee_m.dnshub.domain.adguard.AdGuardBlockingAnswer
import org.rafee_m.dnshub.domain.adguard.checkBlockingAnswer
import org.rafee_m.dnshub.domain.adguard.parseBlockTtl
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/**
 * How blocked domains are answered (plan 2026-12-25-adguard-advanced, Task 3). It has a Save button, unlike the switches,
 * because a custom answer needs an address first. What was chosen and typed survives a rotation; nothing here is secret.
 *
 * @param stored AdGuard's answer now. One this version doesn't know leaves nothing chosen, and any other can be picked.
 * @param busy another change of this page is running: Save waits.
 */
@Composable
internal fun AdGuardAnswerDialog(
    stored: AdGuardBlockingMode,
    busy: Boolean,
    onSave: (AdGuardAnswerInput.Valid) -> Unit,
    onDismiss: () -> Unit,
    initial: AdGuardBlockingAnswer? = stored.answer,
    initialIpv4: String = stored.ipv4.orEmpty(),
) {
    var answer by rememberSaveable { mutableStateOf(initial) }
    var ipv4 by rememberSaveable { mutableStateOf(initialIpv4) }
    var ipv6 by rememberSaveable { mutableStateOf(stored.ipv6.orEmpty()) }
    val input = answer?.let { checkBlockingAnswer(it, ipv4, ipv6) }
    FormDialog(
        title = stringResource(R.string.adguard_advanced_answer),
        confirmLabel = stringResource(R.string.save),
        confirmEnabled = input is AdGuardAnswerInput.Valid && !busy,
        onConfirm = { if (input is AdGuardAnswerInput.Valid) onSave(input) },
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; four rows, two fields and the keyboard need it.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            AdGuardRadioRows(
                options = AdGuardBlockingAnswer.entries.map { AdGuardChoice(it, stringResource(it.title()), it.hint()) },
                selected = answer,
                enabled = true,
                onSelect = { answer = it },
            )
            if (answer == AdGuardBlockingAnswer.CustomIp) {
                val wrong = input as? AdGuardAnswerInput.Invalid
                AddressField(
                    label = stringResource(R.string.adguard_advanced_ipv4),
                    value = ipv4,
                    onValueChange = { ipv4 = it },
                    problem = if (wrong?.ipv4Wrong == true) stringResource(R.string.adguard_advanced_ipv4_error) else null,
                    imeAction = ImeAction.Next,
                )
                AddressField(
                    label = stringResource(R.string.adguard_advanced_ipv6),
                    value = ipv6,
                    onValueChange = { ipv6 = it },
                    problem = if (wrong?.ipv6Wrong == true) stringResource(R.string.adguard_advanced_ipv6_error) else null,
                    hint = stringResource(R.string.adguard_advanced_ip_one),
                    imeAction = ImeAction.Done,
                )
            } else if (stored.answer == AdGuardBlockingAnswer.CustomIp) {
                Note(stringResource(R.string.adguard_advanced_answer_forget))
            }
            Note(stringResource(R.string.adguard_advanced_answer_scope))
        }
    }
}

/** How long devices keep the answer to a blocked request. */
@Composable
internal fun AdGuardTtlDialog(
    stored: Int,
    busy: Boolean,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
    initial: String = stored.toString(),
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val seconds = remember(text) { parseBlockTtl(text) }
    val rule = stringResource(R.string.adguard_advanced_ttl_error)
    // An emptied field isn't a mistake yet, but there is nothing to save either.
    val problem = rule.takeIf { seconds == null && text.isNotBlank() }
    FormDialog(
        title = stringResource(R.string.adguard_advanced_ttl),
        confirmLabel = stringResource(R.string.save),
        confirmEnabled = seconds != null && !busy,
        onConfirm = { seconds?.let(onSave) },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                isError = problem != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().semantics { if (problem != null) error(problem) },
                supportingText = { Text(rule) },
            )
            Note(stringResource(R.string.adguard_advanced_ttl_description))
            Note(stringResource(R.string.adguard_advanced_ttl_adult))
        }
    }
}

@Composable
internal fun AddressField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    problem: String?,
    imeAction: ImeAction,
    hint: String? = null,
    enabled: Boolean = true,
) = OutlinedTextField(
    value = value,
    enabled = enabled,
    onValueChange = onValueChange,
    label = { Text(label) },
    isError = problem != null,
    singleLine = true,
    keyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Uri,
        imeAction = imeAction,
    ),
    shape = RoundedCornerShape(12.dp),
    // TalkBack reads the reason with the field, instead of the library's "Error: invalid input".
    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).semantics { if (problem != null) error(problem) },
    supportingText = (problem ?: hint)?.let { { Text(it) } },
)

@Composable
private fun Note(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 12.dp),
)

internal fun AdGuardBlockingAnswer.title(): Int = when (this) {
    AdGuardBlockingAnswer.ZeroIp -> R.string.adguard_advanced_answer_zero
    AdGuardBlockingAnswer.Refused -> R.string.adguard_advanced_answer_refused
    AdGuardBlockingAnswer.NxDomain -> R.string.adguard_advanced_answer_nxdomain
    AdGuardBlockingAnswer.CustomIp -> R.string.adguard_advanced_answer_custom
}

@Composable
private fun AdGuardBlockingAnswer.hint(): String = when (this) {
    AdGuardBlockingAnswer.ZeroIp -> stringResource(R.string.adguard_advanced_answer_zero_hint)
    AdGuardBlockingAnswer.Refused, AdGuardBlockingAnswer.NxDomain ->
        stringResource(R.string.adguard_advanced_answer_code_hint, stringResource(title()))
    AdGuardBlockingAnswer.CustomIp -> stringResource(R.string.adguard_advanced_answer_custom_hint)
}

// --- Previews (not seen on a phone; plan Task 3) ---

@Preview(name = "AdGuard answer · light", showBackground = true)
@Preview(name = "AdGuard answer · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAnswerPreview() = AdnsTheme { AdGuardAnswerDialog(AdGuardBlockingMode("NULL_IP"), busy = false, onSave = {}, onDismiss = {}) }

@Preview(name = "AdGuard answer, wrong address · light", showBackground = true)
@Preview(name = "AdGuard answer, wrong address · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAnswerWrongPreview() = AdnsTheme {
    AdGuardAnswerDialog(
        AdGuardBlockingMode("NULL_IP"), busy = false, onSave = {}, onDismiss = {},
        initial = AdGuardBlockingAnswer.CustomIp, initialIpv4 = "1.2.3",
    )
}

@Preview(name = "AdGuard TTL, too large · light", showBackground = true)
@Preview(name = "AdGuard TTL, too large · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardTtlPreview() = AdnsTheme { AdGuardTtlDialog(10, busy = false, onSave = {}, onDismiss = {}, initial = "3601") }
