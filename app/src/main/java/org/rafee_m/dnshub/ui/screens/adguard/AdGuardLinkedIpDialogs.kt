package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkDoubts
import org.rafee_m.dnshub.domain.adguard.PhoneNetwork
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDdnsError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDdnsForm
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkedIpUiState

/** The questions of "Linked IPv4 address": AdGuard's website asks some of them, and says nothing about the rest. */
@Composable
internal fun AdGuardLinkQuestionDialog(question: AdGuardLinkQuestion, state: AdGuardLinkedIpUiState, onConfirm: () -> Unit, onDismiss: () -> Unit) =
    when (question) {
        is AdGuardLinkQuestion.Link -> DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_link_ask, question.address),
            body = doubtTexts(question.doubts, question.address, known = state.closed).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.adguard_link_anyway),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
        is AdGuardLinkQuestion.Unlink -> DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_link_unlink_ask),
            body = listOfNotNull(
                stringResource(R.string.adguard_link_unlink_body),
                when {
                    !question.hasDdns -> null
                    question.ddnsName == null -> stringResource(R.string.adguard_link_unlink_ddns)
                    else -> stringResource(R.string.adguard_link_unlink_ddns_name, question.ddnsName)
                },
            ).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.adguard_link_unlink),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
        AdGuardLinkQuestion.RemoveDdns -> DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_ddns_remove_ask),
            body = stringResource(R.string.adguard_ddns_remove_body),
            confirmLabel = stringResource(R.string.adguard_ddns_remove),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

/**
 * Why linking may not do what the user wants, one paragraph each.
 *
 * @param known "Deny other protocols" is known to be on; otherwise it couldn't be read.
 */
@Composable
private fun doubtTexts(doubts: AdGuardLinkDoubts, address: String, known: Boolean): List<String> = listOfNotNull(
    when (doubts.network) {
        PhoneNetwork.Home -> null
        PhoneNetwork.Vpn -> stringResource(R.string.adguard_link_ask_vpn, address)
        PhoneNetwork.Other -> stringResource(R.string.adguard_link_ask_mobile, address)
    },
    doubts.takenFrom?.let { other ->
        if (other.name == null) stringResource(R.string.adguard_link_ask_taken_unnamed) else stringResource(R.string.adguard_link_ask_taken, other.name)
    },
    if (doubts.notRecognized) stringResource(if (known) R.string.adguard_link_ask_closed else R.string.adguard_link_ask_closed_unknown) else null,
)

/** The DDNS name. What speaks against it is said here, and the button then says "Save anyway". */
@Composable
internal fun AdGuardDdnsDialog(form: AdGuardDdnsForm, state: AdGuardLinkedIpUiState, onText: (String) -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
    val here = state.connection?.address?.takeIf(String::isNotEmpty)
    FormDialog(
        title = stringResource(R.string.adguard_ddns_configure),
        confirmLabel = stringResource(if (form.doubts == null) R.string.save else R.string.adguard_ddns_save_anyway),
        submitting = form.submitting,
        onConfirm = onSave,
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; the texts with a large font and the keyboard need it.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                if (here == null) stringResource(R.string.adguard_ddns_dialog) else stringResource(R.string.adguard_ddns_dialog_address, here),
                style = MaterialTheme.typography.bodyMedium,
            )
            AddressField(
                label = stringResource(R.string.adguard_ddns_hostname),
                value = form.text,
                onValueChange = onText,
                problem = form.error?.let { ddnsErrorText(it) },
                imeAction = ImeAction.Done,
                enabled = !form.submitting,
            )
            form.doubts?.let { doubts ->
                Text(
                    text = doubtTexts(doubts, here.orEmpty(), known = state.closed).joinToString("\n\n"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ddnsErrorText(error: AdGuardDdnsError): String = stringResource(
    when (error) {
        AdGuardDdnsError.Invalid -> R.string.adguard_ddns_invalid
        AdGuardDdnsError.Refused -> R.string.adguard_ddns_refused
        AdGuardDdnsError.Offline -> R.string.network_error_please_try_again
        AdGuardDdnsError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
        AdGuardDdnsError.Unknown -> R.string.unknown_error
    },
)

// --- Previews (not seen on a phone) ---

private val previewState = AdGuardLinkedIpUiState(
    device = previewLinkedDevice.copy(dohPasswordOnly = true),
    connection = AdGuardConnection("203.0.113.7", AdGuardAddressUse.OtherDevice("Games console")),
)
private val previewDoubts = AdGuardLinkDoubts(PhoneNetwork.Other, AdGuardAddressUse.OtherDevice("Games console"), notRecognized = true)

@Preview(name = "Link anyway? · light")
@Preview(name = "Link anyway? · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Link anyway? · 200 % font", fontScale = 2f)
@Composable
private fun AdGuardLinkQuestionPreview() = AdnsTheme { AdGuardLinkQuestionDialog(AdGuardLinkQuestion.Link("203.0.113.7", previewDoubts), previewState, {}, {}) }

@Preview(name = "DDNS name refused · light")
@Composable
private fun AdGuardDdnsRefusedPreview() =
    AdnsTheme { AdGuardDdnsDialog(AdGuardDdnsForm("home.example.org", error = AdGuardDdnsError.Refused), previewState, {}, {}, {}) }
