package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountSettingsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountSettingsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

// "Logs and Statistics" of the account page: what AdGuard keeps of the account's requests (plan 2026-12-30-adguard-account-settings, Task 3).

/** One instance for the account page, the time zones and the pause schedule. */
@Composable
internal fun adGuardAccountSettingsViewModel(): AdGuardAccountSettingsViewModel =
    viewModel(key = AdGuardAccountSettingsViewModel.KEY, factory = AdGuardAccountSettingsViewModel.Factory)

/** Which retention's list is open. An enum can be saved, so a rotation doesn't close it. */
internal enum class AdGuardKept { Log, Statistics }

internal class AdGuardAccountSettingsActions(
    val onChange: (AdGuardAccountChange) -> Unit,
    val onRetention: (AdGuardKept) -> Unit,
    val onTimezone: () -> Unit,
    val onRetry: () -> Unit,
    val onOpenWebsite: () -> Unit,
)

/** The group as an item of the account page's list. */
internal fun LazyListScope.adGuardAccountSettingsItem(state: AdGuardAccountSettingsUiState, actions: AdGuardAccountSettingsActions) =
    item(key = "account-settings") {
        AdGuardGroup(stringResource(R.string.adguard_clear_section), stringResource(R.string.adguard_clear_section_desc)) {
            val error = state.error
            when {
                !state.available -> NavigationSettingRow(
                    title = stringResource(R.string.adguard_account_kept_website),
                    description = stringResource(R.string.adguard_clear_api_key),
                    trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = actions.onOpenWebsite,
                )
                state.settings != null -> {
                    // What stands below may be old. Without a connection the page says so at its top already.
                    if (error != null && error != AdGuardLoadError.Offline) SettingsError(error, actions.onRetry)
                    SettingRows(state, actions)
                }
                error != null -> SettingsError(error, actions.onRetry)
                // The rest of the page is there already, so a small one.
                else -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp)) }
            }
        }
    }

@Composable
private fun SettingsError(error: AdGuardLoadError, onRetry: () -> Unit) = LoadingError(
    message = stringResource(if (error == AdGuardLoadError.Offline) R.string.network_error_please_try_again else R.string.unknown_error),
    onAction = onRetry,
)

@Composable
private fun SettingRows(state: AdGuardAccountSettingsUiState, actions: AdGuardAccountSettingsActions) {
    SettingSwitch(
        state = state,
        title = stringResource(R.string.adguard_account_log),
        description = stringResource(R.string.adguard_account_log_description),
        value = state.logging,
        change = AdGuardAccountChange::Logging,
        position = segmentPosition(0, 5),
        onChange = actions.onChange,
    )
    ValueRow(
        title = stringResource(R.string.adguard_account_log_retention),
        value = state.logRetention?.let { stringResource(it.label()) },
        saving = state.saving is AdGuardAccountChange.LogRetention,
        position = segmentPosition(1, 5),
        onClick = { actions.onRetention(AdGuardKept.Log) },
    )
    ValueRow(
        title = stringResource(R.string.adguard_account_statistics_retention),
        value = state.statisticsRetention?.let { stringResource(it.label()) },
        saving = state.saving is AdGuardAccountChange.StatisticsRetention,
        position = segmentPosition(2, 5),
        onClick = { actions.onRetention(AdGuardKept.Statistics) },
    )
    ValueRow(
        title = stringResource(R.string.adguard_account_timezone),
        value = state.timezone?.label,
        saving = state.saving is AdGuardAccountChange.Timezone,
        position = segmentPosition(3, 5),
        onClick = actions.onTimezone,
    )
    SettingSwitch(
        state = state,
        title = stringResource(R.string.adguard_account_reports),
        description = stringResource(R.string.adguard_account_reports_description),
        value = state.reports,
        change = AdGuardAccountChange::Reports,
        position = segmentPosition(4, 5),
        onChange = actions.onChange,
    )
}

@Composable
private fun SettingSwitch(
    state: AdGuardAccountSettingsUiState,
    title: String,
    description: String,
    value: Boolean?,
    change: (Boolean) -> AdGuardAccountChange,
    position: SegmentPosition,
    onChange: (AdGuardAccountChange) -> Unit,
) = Column(Modifier.unavailable(value == null)) {
    ToggleSettingRow(
        title = title,
        // An unknown switch looks like "off", so it has to say that it isn't known.
        description = if (value == null) stringResource(R.string.adguard_advanced_unknown) else description,
        checked = value == true,
        position = position,
        enabled = state.saving == null && value != null,
        saving = state.saving != null && state.saving == value?.let(change),
        toggle = { checked, onToggle -> Switch(checked = checked, onCheckedChange = onToggle) },
        onCheckedChange = { onChange(change(it)) },
    )
}

/** A setting with a value that is chosen from a list; [value] is `null` when it couldn't be read: then there is nothing to change. */
@Composable
internal fun ValueRow(title: String, value: String?, saving: Boolean, position: SegmentPosition, onClick: () -> Unit) =
    Column(Modifier.unavailable(value == null)) {
        NavigationSettingRow(
            title = title,
            description = value ?: stringResource(R.string.adguard_advanced_unknown),
            position = position,
            enabled = value != null && !saving,
            trailing = {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            },
            onClick = onClick,
        )
    }

/** The website's six values. What "None" does differs between the two, and the website doesn't say it. */
@Composable
internal fun AdGuardRetentionDialog(kept: AdGuardKept, stored: AdGuardRetention?, busy: Boolean, onSave: (AdGuardRetention) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(stored) }
    val log = kept == AdGuardKept.Log
    FormDialog(
        title = stringResource(if (log) R.string.adguard_account_log_retention else R.string.adguard_account_statistics_retention),
        confirmLabel = stringResource(R.string.save),
        confirmEnabled = chosen != null && chosen != stored && !busy,
        onConfirm = { chosen?.let(onSave) },
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; six rows need it on small phones and with a large font.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val none = stringResource(if (log) R.string.adguard_account_log_none_hint else R.string.adguard_account_statistics_none_hint)
            AdGuardRadioRows(
                options = AdGuardRetention.entries.map { AdGuardChoice(it, stringResource(it.label()), none.takeIf { _ -> it == AdGuardRetention.None }) },
                selected = chosen,
                enabled = true,
                onSelect = { chosen = it },
            )
        }
    }
}

/** What stands over the account page and the time zones: the question before a change, and the message when one failed. Both go with the page. */
@Composable
internal fun AdGuardAccountSettingsHost(state: AdGuardAccountSettingsUiState, viewModel: AdGuardAccountSettingsViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    DisposableEffect(viewModel, context) {
        // Not when Android only builds the page again, as after turning the phone.
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) viewModel.pageLeft() }
    }
    state.question?.let { AdGuardAccountQuestionDialog(it, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss) }
    val text = state.notice?.let { accountNoticeText(it) }
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        try {
            snackbar.showSnackbar(text)
        } finally {
            viewModel.consumeNotice()
        }
    }
}

/** The settings pages' other messages speak of a server. */
@Composable
private fun accountNoticeText(notice: AdGuardSettingsNotice): String = when (notice) {
    is AdGuardSettingsNotice.Failed -> when (notice.error) {
        AdGuardSettingWriteError.Offline, AdGuardSettingWriteError.TooManyRequests -> adGuardSettingsNoticeText(notice)
        else -> stringResource(R.string.unknown_error)
    }
}

@Composable
internal fun AdGuardAccountQuestionDialog(
    question: AdGuardAccountQuestion,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    nowMillis: Long = remember(question) { System.currentTimeMillis() },
) {
    when (question) {
        is AdGuardAccountQuestion.Lockout ->
            AdGuardPhoneLockoutDialog(
                server = question.server,
                certain = false,
                byCategory = question.byCategory,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                cause = stringResource(R.string.adguard_account_timezone_lockout),
            )
        is AdGuardAccountQuestion.Deletes -> {
            val change = question.change
            val log = change is AdGuardAccountChange.LogRetention
            val new = (change as? AdGuardAccountChange.LogRetention)?.value ?: (change as? AdGuardAccountChange.StatisticsRetention)?.value ?: return
            val since = shortDateTime(nowMillis - new.millis, LocalConfiguration.current.locales[0])
            DestructiveConfirmationDialog(
                title = stringResource(if (log) R.string.adguard_account_reduce_log_title else R.string.adguard_account_reduce_statistics_title),
                body = when {
                    new == AdGuardRetention.None && log -> stringResource(R.string.adguard_account_reduce_log_none)
                    new == AdGuardRetention.None -> stringResource(R.string.adguard_account_reduce_statistics_none)
                    log -> stringResource(R.string.adguard_account_reduce_log, since)
                    else -> stringResource(R.string.adguard_account_reduce_statistics, since)
                },
                confirmLabel = stringResource(R.string.adguard_account_reduce),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }
    }
}

// --- Previews (not seen on a phone) ---

@Preview(name = "Retention · light", showBackground = true)
@Preview(name = "Retention · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Retention · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardRetentionPreview() = AdnsTheme { AdGuardRetentionDialog(AdGuardKept.Log, AdGuardRetention.Days90, busy = false, onSave = {}, onDismiss = {}) }

@Preview(name = "Reduce retention · light", showBackground = true)
@Preview(name = "Reduce retention · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardReducePreview() = AdnsTheme {
    AdGuardAccountQuestionDialog(AdGuardAccountQuestion.Deletes(AdGuardAccountChange.LogRetention(AdGuardRetention.Hours24)), {}, {}, nowMillis = 1_798_000_000_000)
}
