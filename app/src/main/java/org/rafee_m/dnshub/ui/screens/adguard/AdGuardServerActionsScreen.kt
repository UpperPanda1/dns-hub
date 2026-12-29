package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFileProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardImportRisk
import org.rafee_m.dnshub.domain.adguard.settingsFileName
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsDialog
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsViewModel

// The previews are in AdGuardServerActionsDialogs.kt, with the dialogs.

/** AdGuard's own files say "json"; some file apps call one plain text, or nothing at all. What isn't one is noticed when it is read. */
private val SETTINGS_FILE_TYPES = arrayOf("application/json", "text/*", "application/octet-stream")

/**
 * Settings → Server actions: export, import and reset the settings of the AdGuard server being configured, clear its logs and statistics, remove its
 * devices (plans 2026-12-29-adguard-server-actions, Task 4, and 2026-12-29-adguard-clear-and-remove; the website's *Server settings*, Actions).
 *
 * The website replaces all settings as soon as a file is chosen. Here a question first says what would change, and an import or a reset can be taken
 * back: right away in the message, and as long as it is possible with a row of its own.
 */
@Composable
fun AdGuardServerActionsScreen(onBack: () -> Unit) {
    val viewModel: AdGuardServerActionsViewModel = viewModel(key = "adguard-server-actions", factory = AdGuardServerActionsViewModel.factory)
    val state by viewModel.state.collectAsState()
    val clear = adGuardClearViewModel("server")
    val snackbar = remember { SnackbarHostState() }
    val noFileApp = { viewModel.say(AdGuardServerActionsMessage.NoFileApp) }
    val server = state.account?.let { it.profileName ?: it.profileId }.orEmpty()

    AdGuardServerActionsContent(
        state = state,
        onBack = onBack,
        onExport = rememberFileSaver("application/json", settingsFileName(server), viewModel::exportTo, noFileApp),
        onImport = rememberFilePicker(SETTINGS_FILE_TYPES, viewModel::fileChosen, noFileApp),
        onReset = viewModel::askReset,
        onUndo = viewModel::undo,
        onClear = { what -> state.account?.let { account -> account.profileId?.let { clear.ask(what, AdGuardClearScope.Server(it, server)) } } },
        onRemoveDevices = viewModel::askRemoveDevices,
        snackbarHostState = snackbar,
    )
    AdGuardClearHost(clear, snackbar)

    when (val dialog = state.dialog) {
        is AdGuardServerActionsDialog.Import ->
            AdGuardSettingsImportDialog(dialog, server, busy = state.busy != null, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
        is AdGuardServerActionsDialog.Reset ->
            AdGuardSettingsResetDialog(dialog, server, busy = state.busy != null, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
        is AdGuardServerActionsDialog.RemoveDevices ->
            AdGuardRemoveDevicesDialog(dialog, server, busy = state.busy != null, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
        null -> Unit
    }
    when (val risk = state.asking) {
        is AdGuardImportRisk.LocksOut -> AdGuardLockoutDialog(
            risk = risk.risk,
            busy = false,
            byCategory = risk.byCategory,
            onConfirm = { viewModel.confirmRisk() },
            onDismiss = viewModel::dismissRisk,
        )
        is AdGuardImportRisk.OwnList -> AdGuardOwnListDialog(risk.offer, onConfirm = viewModel::confirmRisk, onDismiss = viewModel::dismissRisk)
        null -> Unit
    }
    AdGuardServerActionsMessages(state, snackbar, viewModel::consumeMessage, viewModel::undo)
}

@Composable
internal fun AdGuardServerActionsContent(
    state: AdGuardServerActionsUiState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onReset: () -> Unit,
    onUndo: () -> Unit,
    onClear: (AdGuardClearWhat) -> Unit,
    onRemoveDevices: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_actions_title),
        description = state.account?.let { it.profileName ?: it.profileId }?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        snackbarHostState = snackbarHostState,
    ) {
        item(key = "settings") {
            AdGuardGroup(stringResource(R.string.settings)) {
                ActionRow(
                    state, AdGuardServerAction.Export, Icons.Filled.SaveAlt, SegmentPosition.First, onExport,
                    title = stringResource(R.string.adguard_actions_export),
                    description = stringResource(R.string.adguard_actions_export_desc),
                )
                ActionRow(
                    state, AdGuardServerAction.Import, Icons.Filled.FileOpen, SegmentPosition.Middle, onImport,
                    title = stringResource(R.string.adguard_actions_import),
                    description = stringResource(R.string.adguard_actions_import_desc),
                )
                ActionRow(
                    state, AdGuardServerAction.Reset, Icons.Filled.RestartAlt, SegmentPosition.Last, onReset,
                    title = stringResource(R.string.adguard_actions_reset),
                    description = stringResource(R.string.adguard_actions_reset_desc),
                )
            }
        }
        state.canUndo?.let { done ->
            item(key = "undo") {
                Column(Modifier.padding(bottom = 20.dp)) {
                    ActionRow(
                        state, AdGuardServerAction.Undo, Icons.AutoMirrored.Filled.Undo, SegmentPosition.Single, onUndo,
                        title = stringResource(if (done == AdGuardServerAction.Reset) R.string.adguard_actions_undo_reset else R.string.adguard_actions_undo_import),
                        description = stringResource(R.string.adguard_actions_undo_desc),
                    )
                }
            }
        }
        item(key = "clear") {
            AdGuardGroup(stringResource(R.string.adguard_actions_clear_group), stringResource(R.string.adguard_actions_clear_group_desc)) {
                AdGuardClearRow(AdGuardClearWhat.Logs, SegmentPosition.First, state.canStart, onClick = { onClear(AdGuardClearWhat.Logs) })
                AdGuardClearRow(AdGuardClearWhat.Statistics, SegmentPosition.Middle, state.canStart, onClick = { onClear(AdGuardClearWhat.Statistics) })
                AdGuardIrreversibleRow(
                    title = stringResource(R.string.adguard_actions_remove_devices),
                    icon = Icons.Filled.Delete,
                    position = SegmentPosition.Last,
                    enabled = state.canStart,
                    trailing = runningSign(state, AdGuardServerAction.RemoveDevices),
                    onClick = onRemoveDevices,
                )
            }
        }
    }
}

/** One action. While one runs all of them wait, and its own row shows it: reading a server's settings can take a second or two. */
@Composable
private fun ActionRow(
    state: AdGuardServerActionsUiState,
    action: AdGuardServerAction,
    icon: ImageVector,
    position: SegmentPosition,
    onClick: () -> Unit,
    title: String,
    description: String,
) = ActionSettingRow(
    title = title,
    description = description,
    position = position,
    enabled = state.canStart,
    leading = { Icon(icon, contentDescription = null) },
    trailing = runningSign(state, action),
    onClick = onClick,
)

private fun runningSign(state: AdGuardServerActionsUiState, action: AdGuardServerAction): (@Composable () -> Unit)? =
    if (state.busy == action) ({ CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }) else null

/** The page's messages; one about an import or a reset has "Undo". */
@Composable
private fun AdGuardServerActionsMessages(
    state: AdGuardServerActionsUiState,
    host: SnackbarHostState,
    onShown: (AdGuardServerActionsMessage) -> Unit,
    onUndo: () -> Unit,
) {
    val message = state.message
    val text = message?.let { actionsMessageText(it) }
    val undo = stringResource(R.string.adguard_log_rule_undo).takeIf { message.isAboutAChange() && state.canUndo != null }
    LaunchedEffect(message) {
        if (message == null || text == null) return@LaunchedEffect
        // Long, and longer still when the user's accessibility settings ask for it.
        val result = host.showSnackbar(text, undo, duration = SnackbarDuration.Long)
        // Only once it was really over: after turning the phone it is shown again, with its "Undo".
        onShown(message)
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}

private fun AdGuardServerActionsMessage?.isAboutAChange(): Boolean = when (this) {
    is AdGuardServerActionsMessage.Done -> action == AdGuardServerAction.Import || action == AdGuardServerAction.Reset
    AdGuardServerActionsMessage.Unsure -> true
    is AdGuardServerActionsMessage.Failed, is AdGuardServerActionsMessage.CantUse, AdGuardServerActionsMessage.NotSaved,
    AdGuardServerActionsMessage.NoFileApp, AdGuardServerActionsMessage.NoDevices, AdGuardServerActionsMessage.UnsureRemoved, null,
    -> false
}

@Composable
private fun actionsMessageText(message: AdGuardServerActionsMessage): String = when (message) {
    is AdGuardServerActionsMessage.Done -> stringResource(
        when (message.action) {
            AdGuardServerAction.Export -> R.string.adguard_actions_exported
            AdGuardServerAction.Import -> R.string.adguard_actions_imported
            AdGuardServerAction.Reset -> R.string.adguard_actions_was_reset
            AdGuardServerAction.Undo -> R.string.adguard_log_rule_done_undone
            AdGuardServerAction.RemoveDevices -> R.string.adguard_actions_devices_removed
        },
    )
    is AdGuardServerActionsMessage.Failed ->
        if (message.action == AdGuardServerAction.Undo && message.error == AdGuardServerActionError.ChangedElsewhere) {
            stringResource(R.string.adguard_actions_error_not_undone)
        } else {
            actionErrorText(message.error)
        }
    is AdGuardServerActionsMessage.CantUse -> stringResource(
        when (message.problem) {
            AdGuardSettingsFileProblem.Unreadable -> R.string.adguard_rules_file_unreadable
            AdGuardSettingsFileProblem.TooBig -> R.string.adguard_rules_file_too_big
            AdGuardSettingsFileProblem.NotSettings -> R.string.adguard_actions_not_settings
        },
    )
    AdGuardServerActionsMessage.Unsure -> stringResource(R.string.adguard_actions_unsure)
    AdGuardServerActionsMessage.NotSaved -> stringResource(R.string.adguard_rules_not_exported)
    AdGuardServerActionsMessage.NoFileApp -> stringResource(R.string.adguard_rules_no_file_app)
    AdGuardServerActionsMessage.NoDevices -> stringResource(R.string.adguard_servers_delete_no_devices)
    AdGuardServerActionsMessage.UnsureRemoved -> stringResource(R.string.adguard_actions_devices_unsure)
}

@Composable
internal fun actionErrorText(error: AdGuardServerActionError): String = stringResource(
    when (error) {
        AdGuardServerActionError.Offline -> R.string.network_error_please_try_again
        AdGuardServerActionError.NotAllowed -> R.string.adguard_settings_error_not_allowed
        AdGuardServerActionError.Gone -> R.string.adguard_actions_error_gone
        AdGuardServerActionError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
        AdGuardServerActionError.RuleLimit -> R.string.adguard_actions_error_rules
        AdGuardServerActionError.CommentLimit -> R.string.adguard_actions_error_comments
        AdGuardServerActionError.AccessLimit -> R.string.adguard_actions_error_access
        AdGuardServerActionError.PlanRequired -> R.string.adguard_actions_error_plan
        AdGuardServerActionError.BadFile -> R.string.adguard_actions_error_file
        AdGuardServerActionError.ChangedElsewhere -> R.string.adguard_actions_error_changed
        AdGuardServerActionError.Unknown -> R.string.unknown_error
    },
)
