package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardClearQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardClearViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

// "Clear logs" and "Clear statistics", the same on every page that has them (plan 2026-12-29-adguard-clear-and-remove, Task 4).

/** The page's own [AdGuardClearViewModel]; [place] keeps one page's question and message off the others. */
@Composable
internal fun adGuardClearViewModel(place: String): AdGuardClearViewModel =
    viewModel(key = "adguard-clear-$place", factory = AdGuardClearViewModel.factory)

/**
 * The question over the page and the message after it. The page itself only calls [AdGuardClearViewModel.ask].
 *
 * @param onCleared reads the page's numbers again.
 */
@Composable
internal fun AdGuardClearHost(clear: AdGuardClearViewModel, snackbar: SnackbarHostState, onCleared: () -> Unit = {}) {
    val state by clear.state.collectAsState()
    val readAgain by rememberUpdatedState(onCleared)
    state.question?.let { AdGuardClearDialog(it, onConfirm = clear::confirm, onDismiss = clear::dismiss) }
    val message = state.message
    val text = message?.let {
        stringResource(
            when (it.what) {
                AdGuardClearWhat.Logs -> if (it.confirmed) R.string.adguard_clear_logs_done else R.string.adguard_clear_logs_started
                AdGuardClearWhat.Statistics -> if (it.confirmed) R.string.adguard_clear_stats_done else R.string.adguard_clear_stats_started
            },
        )
    }
    // Before the message, which stands for seconds: the old numbers shouldn't.
    LaunchedEffect(state.readAgain) {
        if (state.readAgain) {
            readAgain()
            clear.consumeReadAgain()
        }
    }
    LaunchedEffect(message) {
        if (text == null) return@LaunchedEffect
        try {
            snackbar.showSnackbar(text)
        } finally {
            clear.consumeMessage()
        }
    }
}

@Composable
internal fun AdGuardClearDialog(question: AdGuardClearQuestion, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val logs = question.what == AdGuardClearWhat.Logs
    val body = when (val scope = question.scope) {
        is AdGuardClearScope.Device ->
            stringResource(if (logs) R.string.adguard_clear_logs_device else R.string.adguard_clear_stats_device, scope.name)
        is AdGuardClearScope.Server ->
            stringResource(if (logs) R.string.adguard_clear_logs_server else R.string.adguard_clear_stats_server, scope.name)
        AdGuardClearScope.Account -> stringResource(if (logs) R.string.adguard_clear_logs_account else R.string.adguard_clear_stats_account)
    }
    DestructiveConfirmationDialog(
        title = stringResource(if (logs) R.string.adguard_clear_logs_title else R.string.adguard_clear_stats_title),
        body = listOfNotNull(body, if (logs) null else stringResource(R.string.adguard_clear_stats_hour)).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.adguard_clear_confirm),
        submitting = question.submitting,
        errorMessage = question.error?.let { error ->
            if (error == AdGuardSettingWriteError.Gone && question.scope is AdGuardClearScope.Device) {
                stringResource(R.string.adguard_device_gone)
            } else {
                adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(error))
            }
        },
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** A row in the error colour, as "Remove device": what it does can't be undone. */
@Composable
internal fun AdGuardIrreversibleRow(
    title: String,
    icon: ImageVector,
    position: SegmentPosition,
    enabled: Boolean,
    onClick: () -> Unit,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) = ResourceSettingRow(
    title = title,
    // The row's own title style (LocalTextStyle), only in the error colour.
    titleContent = { Text(title, color = MaterialTheme.colorScheme.error) },
    description = description,
    leading = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
    trailing = trailing,
    position = position,
    enabled = enabled,
    alignment = Alignment.CenterVertically,
    onClick = onClick,
)

/** "Clear logs" or "Clear statistics". */
@Composable
internal fun AdGuardClearRow(what: AdGuardClearWhat, position: SegmentPosition, enabled: Boolean, onClick: () -> Unit, description: String? = null) =
    AdGuardIrreversibleRow(
        title = stringResource(if (what == AdGuardClearWhat.Logs) R.string.adguard_clear_logs else R.string.adguard_clear_stats),
        icon = Icons.Filled.DeleteSweep,
        position = position,
        enabled = enabled,
        onClick = onClick,
        description = description,
    )

/** For an API key, which can't: the row leads to the website. */
@Composable
internal fun AdGuardClearOnWebsiteRow(title: String, position: SegmentPosition, onClick: () -> Unit) = ResourceSettingRow(
    title = title,
    description = stringResource(R.string.adguard_clear_api_key),
    leading = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
    trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
    position = position,
    alignment = Alignment.CenterVertically,
    onClick = onClick,
)

// --- Previews (not seen on a phone) ---

@Preview(name = "Clear logs · server · light", showBackground = true)
@Preview(name = "Clear logs · server · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardClearLogsPreview() =
    AdnsTheme { AdGuardClearDialog(AdGuardClearQuestion(AdGuardClearWhat.Logs, AdGuardClearScope.Server("s1", "Main")), {}, {}) }

@Preview(name = "Clear statistics · account, failed · light", showBackground = true)
@Preview(name = "Clear statistics · account, failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Clear statistics · account, failed · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardClearStatisticsPreview() = AdnsTheme {
    AdGuardClearDialog(AdGuardClearQuestion(AdGuardClearWhat.Statistics, AdGuardClearScope.Account, error = AdGuardSettingWriteError.Offline), {}, {})
}
