package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneFate
import org.rafee_m.dnshub.domain.adguard.AdGuardServerDeletion
import org.rafee_m.dnshub.ui.components.dialogs.BaseDialog
import org.rafee_m.dnshub.ui.components.dialogs.ConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAlreadyMoved
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerDeleteFailure
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServersDialog
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

/** What the dialogs of the Servers page can do. */
class AdGuardServerDialogActions(
    val onName: (String) -> Unit = {},
    val onConfirmName: () -> Unit = {},
    val onMoveTo: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onOpenWebsite: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** The dialogs over the Servers page (plan 2026-12-25-adguard-servers, Task 4). */
@Composable
internal fun AdGuardServersDialogs(dialog: AdGuardServersDialog, actions: AdGuardServerDialogActions) = when (dialog) {
    AdGuardServersDialog.LimitReached -> ConfirmationDialog(
        title = stringResource(R.string.adguard_servers_limit_title),
        body = stringResource(R.string.adguard_servers_limit_body),
        confirmLabel = stringResource(R.string.adguard_pause_open_website),
        onConfirm = actions.onOpenWebsite,
        onDismiss = actions.onDismiss,
    )
    is AdGuardServersDialog.Name -> NameDialog(dialog, actions)
    is AdGuardServersDialog.Delete -> DeleteDialog(dialog, actions)
}

@Composable
private fun NameDialog(dialog: AdGuardServersDialog.Name, actions: AdGuardServerDialogActions) = FormDialog(
    title = stringResource(if (dialog.server == null) R.string.adguard_servers_create else R.string.adguard_servers_name),
    confirmLabel = stringResource(R.string.save),
    body = if (dialog.server == null) stringResource(R.string.adguard_servers_create_body) else null,
    submitting = dialog.submitting,
    errorMessage = dialog.failure?.let { nameFailureText(it) },
    onConfirm = actions.onConfirmName,
    onDismiss = actions.onDismiss,
) {
    OutlinedTextField(
        value = dialog.text,
        onValueChange = actions.onName,
        label = { Text(stringResource(R.string.adguard_servers_name)) },
        isError = dialog.error != null,
        enabled = !dialog.submitting,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onConfirmName() }),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        supportingText = dialog.error?.let { error ->
            {
                Text(
                    stringResource(
                        when (error) {
                            AdGuardNameError.Required -> R.string.adguard_device_name_required
                            AdGuardNameError.TooLong -> R.string.adguard_device_name_too_long
                        },
                    ),
                )
            }
        },
    )
}

/**
 * "Delete server?": what goes, what happens to each device, and to this phone. The website promises that all devices move; those added
 * by a link are deleted (live 2026-12-25), so they stand first and in the error colour.
 */
@Composable
private fun DeleteDialog(dialog: AdGuardServersDialog.Delete, actions: AdGuardServerDialogActions) = BaseDialog(
    title = stringResource(R.string.adguard_servers_delete_title),
    confirmLabel = stringResource(R.string.adguard_servers_delete_confirm),
    destructive = true,
    submitting = dialog.submitting,
    confirmEnabled = dialog.canConfirm,
    onConfirm = actions.onConfirmDelete,
    onDismiss = actions.onDismiss,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        dialog.failure?.let { Text(deleteFailureText(it), color = MaterialTheme.colorScheme.error) }
        dialog.alreadyMoved.forEach { AlreadyMoved(it) }
        Text(stringResource(R.string.adguard_servers_delete_body, dialog.server.name))
        val deletion = dialog.deletion
        val target = dialog.moveTo?.name.orEmpty()
        when {
            deletion != null -> Fates(deletion, target, dialog.mayCutOff, dialog.reading)
            dialog.reading -> Text(stringResource(R.string.adguard_servers_delete_reading))
            else -> {
                Text(stringResource(R.string.adguard_servers_delete_unread), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        if (dialog.reading) LinearProgressIndicator(Modifier.fillMaxWidth())
        // Without a device to move, the choice would change nothing.
        if (dialog.targets.size > 1 && deletion?.moved?.isNotEmpty() == true) {
            Column {
                AdGuardGroupLabel(stringResource(R.string.adguard_servers_delete_move_to))
                AdGuardRadioRows(
                    options = dialog.targets.map { AdGuardChoice(it.id, it.name) },
                    selected = dialog.moveTo?.id,
                    enabled = dialog.canChoose,
                    onSelect = actions.onMoveTo,
                )
            }
        }
    }
}

@Composable
private fun Fates(deletion: AdGuardServerDeletion, target: String, mayCutOff: Boolean, reading: Boolean) {
    val warning = MaterialTheme.colorScheme.error
    if (deletion.lost.isNotEmpty()) {
        Text(
            pluralStringResource(R.plurals.adguard_servers_delete_lost, deletion.lost.size, deletion.lost.size, namesText(deletion.lost)),
            color = warning,
        )
    }
    if (deletion.phone == AdGuardPhoneFate.Lost) Text(stringResource(R.string.adguard_servers_delete_phone_lost), color = warning)
    if (deletion.moved.isNotEmpty()) {
        Text(
            pluralStringResource(
                R.plurals.adguard_servers_delete_moved, deletion.moved.size, deletion.moved.size, target, namesText(deletion.moved),
            ),
        )
    }
    if (mayCutOff) {
        CutOffWarning(target)
    } else if (deletion.phone == AdGuardPhoneFate.Moves && !reading) {
        // Not while the new server's settings are still being read: it may refuse this phone.
        Text(stringResource(R.string.adguard_servers_delete_phone_moves))
    }
    if (deletion.moved.isEmpty() && deletion.lost.isEmpty()) Text(stringResource(R.string.adguard_servers_delete_no_devices))
}

/** "Tablet, TV, Laptop and 4 more": a long list would push the buttons' meaning off the screen. */
@Composable
internal fun namesText(names: List<String>): String {
    val shown = names.take(SHOWN_NAMES).joinToString(", ")
    val more = names.size - SHOWN_NAMES
    return if (more > 0) pluralStringResource(R.plurals.adguard_servers_and_more, more, shown, more) else shown
}

private const val SHOWN_NAMES = 3

@Composable
private fun nameFailureText(error: AdGuardSettingWriteError): String = when (error) {
    AdGuardSettingWriteError.Invalid -> stringResource(R.string.adguard_add_device_name_refused)
    AdGuardSettingWriteError.NotAllowed -> stringResource(R.string.adguard_servers_error_not_allowed)
    else -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(error))
}

@Composable
private fun deleteFailureText(failure: AdGuardServerDeleteFailure): String {
    val (what, error) = when (failure) {
        AdGuardServerDeleteFailure.Changed -> R.string.adguard_servers_error_changed to null
        is AdGuardServerDeleteFailure.NotMoved -> R.string.adguard_servers_error_not_moved to failure.error
        is AdGuardServerDeleteFailure.NotDeleted -> R.string.adguard_servers_error_not_deleted to failure.error
    }
    val why = when (error) {
        AdGuardSettingWriteError.Offline -> stringResource(R.string.network_error_please_try_again)
        AdGuardSettingWriteError.NotAllowed -> stringResource(R.string.adguard_servers_error_not_allowed)
        AdGuardSettingWriteError.TooManyRequests -> stringResource(R.string.adguard_add_device_too_many_requests)
        else -> null
    }
    return listOfNotNull(stringResource(what), why).joinToString(" ")
}

/** Devices that were moved before something failed stay moved: said as long as the question is open. */
@Composable
private fun AlreadyMoved(moved: AdGuardAlreadyMoved) {
    Text(
        listOfNotNull(
            stringResource(R.string.adguard_servers_already_moved, moved.server, namesText(moved.names)),
            stringResource(R.string.adguard_servers_already_moved_phone).takeIf { moved.withPhone },
        ).joinToString(" "),
    )
    if (moved.withPhone && moved.mayCutOff) CutOffWarning(moved.server)
}

@Composable
private fun CutOffWarning(server: String) = Text(
    stringResource(R.string.adguard_move_may_cut_off, server) + " " + stringResource(R.string.adguard_servers_delete_way_back, server),
    color = MaterialTheme.colorScheme.error,
)

// --- Previews (not seen on a phone) ---

private val previewKids = previewServersState.servers[1]
private val previewDelete = AdGuardServersDialog.Delete(
    server = previewKids,
    reading = false,
    deletion = AdGuardServerDeletion(listOf("Tablet"), listOf("Living Room TV"), AdGuardPhoneFate.NotHere),
    targets = previewServersState.servers.take(1),
    moveTo = previewServersState.servers.first(),
)

@Composable
private fun PreviewDialog(dialog: AdGuardServersDialog) = AdnsTheme { AdGuardServersDialogs(dialog, AdGuardServerDialogActions()) }

@Preview(name = "AdGuard servers · create · light")
@Preview(name = "AdGuard servers · create · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CreatePreview() = PreviewDialog(AdGuardServersDialog.Name(server = null, text = "", error = AdGuardNameError.Required))

@Preview(name = "AdGuard servers · rename refused")
@Composable
private fun RenamePreview() = PreviewDialog(AdGuardServersDialog.Name(previewKids, "Children", failure = AdGuardSettingWriteError.Offline))

@Preview(name = "AdGuard servers · limit")
@Composable
private fun LimitPreview() = PreviewDialog(AdGuardServersDialog.LimitReached)

@Preview(name = "AdGuard servers · delete · light")
@Preview(name = "AdGuard servers · delete · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DeletePreview() = PreviewDialog(previewDelete)

@Preview(name = "AdGuard servers · delete, everything at once", heightDp = 900)
@Preview(name = "AdGuard servers · delete, everything at once, large font", heightDp = 900, fontScale = 2f)
@Composable
private fun DeleteEverythingPreview() = PreviewDialog(
    previewDelete.copy(
        deletion = AdGuardServerDeletion(listOf("Pixel 9", "Tablet", "Laptop", "PC", "Watch"), listOf("Living Room TV", "Printer"), AdGuardPhoneFate.Moves),
        targets = listOf(previewServersState.servers[0], previewServersState.servers[2]),
        mayCutOff = true,
    ),
)

@Preview(name = "AdGuard servers · delete, this phone by a link")
@Composable
private fun DeletePhonePreview() = PreviewDialog(
    previewDelete.copy(deletion = AdGuardServerDeletion(emptyList(), listOf("My phone"), AdGuardPhoneFate.Lost)),
)

@Preview(name = "AdGuard servers · delete, no devices")
@Composable
private fun DeleteEmptyPreview() = PreviewDialog(
    previewDelete.copy(deletion = AdGuardServerDeletion(emptyList(), emptyList(), AdGuardPhoneFate.NotHere)),
)

@Preview(name = "AdGuard servers · delete, reading")
@Composable
private fun DeleteReadingPreview() = PreviewDialog(AdGuardServersDialog.Delete(previewKids))

@Preview(name = "AdGuard servers · delete, devices couldn't be read")
@Composable
private fun DeleteUnreadPreview() = PreviewDialog(AdGuardServersDialog.Delete(previewKids, reading = false))

@Preview(name = "AdGuard servers · delete refused")
@Composable
private fun DeleteRefusedPreview() = PreviewDialog(
    previewDelete.copy(
        failure = AdGuardServerDeleteFailure.NotMoved(AdGuardSettingWriteError.TooManyRequests),
        alreadyMoved = listOf(AdGuardAlreadyMoved(listOf("Pixel 9"), "Default", withPhone = true, mayCutOff = true)),
    ),
)
