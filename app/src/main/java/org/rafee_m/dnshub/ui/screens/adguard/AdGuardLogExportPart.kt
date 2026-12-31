package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardTimezone
import org.rafee_m.dnshub.data.adguard.logs.ADGUARD_LOG_FILE_NAME
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFormat
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountSettingsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogExportMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogExportUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogExportViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

// "Export logs" of the account page: the row, the choice of a format, Android's "Save as" and the message (plan
// 2026-12-30-adguard-account-settings, Task 4).

/** The row; while a file is being saved it says so and can't be tapped again. */
@Composable
internal fun AdGuardLogExportRow(running: Boolean, position: SegmentPosition, onClick: () -> Unit) = ActionSettingRow(
    title = stringResource(R.string.adguard_log_export),
    description = stringResource(if (running) R.string.adguard_log_export_running else R.string.adguard_log_export_desc),
    position = position,
    enabled = !running,
    leading = { Icon(Icons.Filled.SaveAlt, contentDescription = null) },
    trailing = if (running) ({ CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }) else null,
    onClick = onClick,
)

/** For an API key, which AdGuard's website calls refuse. */
@Composable
internal fun AdGuardLogExportOnWebsiteRow(position: SegmentPosition, onClick: () -> Unit) = ResourceSettingRow(
    title = stringResource(R.string.adguard_log_export),
    description = stringResource(R.string.adguard_clear_api_key),
    leading = { Icon(Icons.Filled.SaveAlt, contentDescription = null) },
    trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
    position = position,
    alignment = Alignment.CenterVertically,
    onClick = onClick,
)

/**
 * What stands over the account page: first the format, then Android's own "Save as", then the message.
 *
 * Android may build the page again while its file picker is open, as after turning the phone. So the format and the account are kept with
 * `rememberSaveable`. When Android closes the whole app meanwhile, to get memory, Settings opens on its first page again, and the place chosen waits
 * until this page is back (as with every "Save as" of the app).
 *
 * @param asking the dialog is open.
 */
@Composable
internal fun AdGuardLogExportHost(
    account: AccountId,
    asking: Boolean,
    onAsked: () -> Unit,
    settings: AdGuardAccountSettingsUiState,
    state: AdGuardLogExportUiState,
    viewModel: AdGuardLogExportViewModel,
    snackbar: SnackbarHostState,
) {
    var format by rememberSaveable { mutableStateOf(AdGuardLogFormat.Csv) }
    var askedFor by rememberSaveable { mutableStateOf<String?>(null) }
    val saveAs = rememberFileSaver(
        type = "application/zip",
        name = ADGUARD_LOG_FILE_NAME,
        onPlace = { place -> askedFor?.let { viewModel.export(AccountId(it), format, place) } },
        onNoApp = { viewModel.noFileApp(account) },
    )
    if (asking) {
        AdGuardLogExportDialog(
            settings = settings,
            selected = format,
            onSelect = { format = it },
            onConfirm = {
                onAsked()
                askedFor = account.value
                saveAs()
            },
            onDismiss = onAsked,
        )
    }
    val message = state.message(account)
    val text = message?.let { exportMessageText(it) }
    LaunchedEffect(message) {
        if (text == null) return@LaunchedEffect
        snackbar.showSnackbar(text)
        // Only once it was really over: after turning the phone it is shown again.
        viewModel.consumeMessage(account)
    }
}

@Composable
private fun exportMessageText(message: AdGuardLogExportMessage): String = when (message) {
    AdGuardLogExportMessage.Saved -> stringResource(R.string.adguard_log_export_saved)
    AdGuardLogExportMessage.NotSaved -> stringResource(R.string.adguard_rules_not_exported)
    AdGuardLogExportMessage.NoFileApp -> stringResource(R.string.adguard_rules_no_file_app)
    is AdGuardLogExportMessage.Failed -> when (message.error) {
        // The others speak of a server's settings.
        AdGuardSettingWriteError.Offline, AdGuardSettingWriteError.TooManyRequests -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(message.error))
        else -> stringResource(R.string.unknown_error)
    }
}

/** Says beforehand what the file doesn't say itself: that its times are wrong by the time zone, and that it will be empty. */
@Composable
internal fun AdGuardLogExportDialog(
    settings: AdGuardAccountSettingsUiState,
    selected: AdGuardLogFormat,
    onSelect: (AdGuardLogFormat) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = FormDialog(
    title = stringResource(R.string.adguard_log_export),
    confirmLabel = stringResource(R.string.save),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
) {
    // The dialog's own content doesn't scroll; a large font needs it.
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val empty = settings.settings?.keeping?.logIsEmpty == true
        Text(stringResource(if (empty) R.string.adguard_log_export_none else R.string.adguard_log_export_body))
        AdGuardRadioRows(
            options = listOf(
                AdGuardChoice(AdGuardLogFormat.Csv, stringResource(R.string.adguard_log_format_csv), stringResource(R.string.adguard_log_export_csv)),
                AdGuardChoice(AdGuardLogFormat.Json, stringResource(R.string.adguard_log_format_json), stringResource(R.string.adguard_log_export_json)),
            ),
            selected = selected,
            enabled = true,
            onSelect = onSelect,
        )
        if (!empty) {
            Text(
                text = settings.timezone?.let { stringResource(R.string.adguard_log_export_times, it.id) }
                    ?: stringResource(R.string.adguard_log_export_times_unknown),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// --- Previews (not seen on a phone) ---

@Preview(name = "Export logs · light", showBackground = true)
@Preview(name = "Export logs · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Export logs · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardLogExportPreview() = AdnsTheme {
    AdGuardLogExportDialog(AdGuardAccountSettingsUiState(), AdGuardLogFormat.Csv, onSelect = {}, onConfirm = {}, onDismiss = {})
}

@Preview(name = "Export logs · nothing kept · light", showBackground = true)
@Composable
private fun AdGuardLogExportEmptyPreview() = AdnsTheme {
    AdGuardLogExportDialog(
        AdGuardAccountSettingsUiState(
            settings = AdGuardAccountSettings(
                protected = true,
                keeping = AdGuardKeeping(logging = true, log = AdGuardRetention.None, statistics = AdGuardRetention.Days90),
                timezone = AdGuardTimezone("Europe/Berlin", "(UTC+01:00) Europe/Berlin"),
                reports = false,
            ),
        ),
        AdGuardLogFormat.Json, onSelect = {}, onConfirm = {}, onDismiss = {},
    )
}
