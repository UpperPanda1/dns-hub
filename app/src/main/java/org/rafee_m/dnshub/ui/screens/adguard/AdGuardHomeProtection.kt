package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardServerProtection
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeServer
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProtectionNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

// Home's protection switches (plan 2026-12-24-adguard-home-switches, Task 3): what the website's Home has, plus a question before the
// whole account is switched off and an undo for a server, which the website hasn't.

/**
 * The switch for the whole account, or one line that says why there is none. It stands above everything else about the account, because
 * it overrides all of it, and away from the big switch, which is this phone's Private DNS.
 */
@Composable
internal fun AccountProtection(state: AdGuardHomeUiState, onChange: (Boolean) -> Unit) {
    val switchOn = state.accountSwitch
    if (switchOn != null) {
        // The words follow AdGuard's answer, the switch the tap. They name the account: right above, this phone's server may be off.
        val on = state.accountOn == true
        ToggleSettingRow(
            title = stringResource(if (on) R.string.adguard_home_account_on_title else R.string.adguard_home_account_off_short),
            description = stringResource(R.string.adguard_home_account_switch_hint),
            checked = switchOn,
            enabled = state.saving == null,
            toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
            onCheckedChange = onChange,
        )
        return
    }
    val reason = when {
        state.account?.hasAdGuardWebApi == false -> R.string.adguard_home_api_key
        // Next to an error card there is nothing to add.
        state.error == null -> R.string.adguard_home_account_unknown
        else -> return
    }
    Text(
        text = stringResource(reason),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

/** A server's own switch, inside its card. The whole line is one switch for fingers and for TalkBack, which also names the server. */
@Composable
internal fun ServerProtection(row: AdGuardHomeServer, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val protection = row.protection ?: return
    val switchOn = row.switchOn ?: return
    val text = stringResource(
        when (protection) {
            AdGuardServerProtection.On -> R.string.adguard_protection_enabled
            AdGuardServerProtection.OnHere -> R.string.adguard_home_server_on_here
            AdGuardServerProtection.Off -> R.string.adguard_protection_disabled
            AdGuardServerProtection.RequestsUsedUp -> R.string.adguard_home_server_used_up
            AdGuardServerProtection.NothingOn -> R.string.adguard_home_server_nothing_on
            AdGuardServerProtection.AccountOff -> R.string.adguard_home_account_off_short
        },
    )
    val off = when (protection) {
        AdGuardServerProtection.Off, AdGuardServerProtection.AccountOff, AdGuardServerProtection.NothingOn,
        AdGuardServerProtection.RequestsUsedUp,
        -> true
        AdGuardServerProtection.On, AdGuardServerProtection.OnHere -> false
    }
    val spoken = stringResource(R.string.adguard_home_server_action, text, row.server.name)
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = switchOn, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold.takeIf { off },
            color = if (off) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { contentDescription = spoken },
        )
        Switch(
            checked = switchOn,
            // The line around it is the switch.
            onCheckedChange = null,
            // As on the website: it can be changed, but does nothing while the account is off.
            modifier = Modifier.alpha(if (protection == AdGuardServerProtection.AccountOff) 0.5f else 1f),
        )
    }
}

/** The question before the whole account goes off, and what became of a change. */
@Composable
internal fun AdGuardHomeOverlay(
    state: AdGuardHomeUiState,
    viewModel: AdGuardHomeViewModel,
    snackbar: SnackbarHostState,
    onOpenWebsite: () -> Unit,
) {
    if (state.askingAccountOff) AccountOffDialog(viewModel::confirmAccountOff, viewModel::dismissAccountOff)
    state.askingLockout?.let { question ->
        val server = question.change.target as? AdGuardProtectionTarget.Server
        AdGuardPhoneLockoutDialog(
            server = server?.let { state.nameOf(it) } ?: state.phoneServer?.name,
            certain = question.certain,
            byCategory = question.byCategory,
            onConfirm = viewModel::confirmLockout,
            onDismiss = viewModel::dismissLockout,
        )
    }

    val notice = state.notice
    val text = notice?.let { protectionNoticeText(it) }
    val action = notice?.let { protectionNoticeAction(it) }
    LaunchedEffect(notice) {
        if (notice == null || text == null) return@LaunchedEffect
        // Long, and longer still when the user's accessibility settings ask for it.
        val result = snackbar.showSnackbar(text, action, duration = SnackbarDuration.Long)
        // Only once it was really over: after a rotation it is shown again, with its action.
        when {
            result != SnackbarResult.ActionPerformed -> viewModel.consumeNotice()
            notice is AdGuardProtectionNotice.Changed -> viewModel.undo()
            else -> {
                viewModel.consumeNotice()
                onOpenWebsite()
            }
        }
    }
}

@Composable
internal fun AccountOffDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) = DestructiveConfirmationDialog(
    title = stringResource(R.string.adguard_home_account_off_title),
    body = stringResource(R.string.adguard_home_account_off_body),
    confirmLabel = stringResource(R.string.adguard_home_disable),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

@Composable
private fun protectionNoticeAction(notice: AdGuardProtectionNotice): String? = when (notice) {
    is AdGuardProtectionNotice.Changed -> stringResource(R.string.adguard_log_rule_undo).takeIf { notice.canUndo }
    is AdGuardProtectionNotice.Failed -> stringResource(R.string.adguard_pause_open_website).takeIf { notice.offerWebsite }
    is AdGuardProtectionNotice.ChosenGone, AdGuardProtectionNotice.Unsure -> null
}

@Composable
private fun protectionNoticeText(notice: AdGuardProtectionNotice): String = when (notice) {
    is AdGuardProtectionNotice.Changed -> when {
        notice.noEffect -> stringResource(R.string.adguard_home_change_no_effect)
        notice.change.target == AdGuardProtectionTarget.Account ->
            stringResource(if (notice.change.on) R.string.adguard_home_account_now_on else R.string.adguard_home_account_now_off)
        else -> stringResource(if (notice.change.on) R.string.adguard_home_now_on else R.string.adguard_home_now_off, notice.name.orEmpty())
    }
    is AdGuardProtectionNotice.Failed -> when (notice.error) {
        // The settings pages' words for these two speak about a server.
        AdGuardSettingWriteError.NotAllowed -> stringResource(R.string.adguard_home_change_not_allowed)
        AdGuardSettingWriteError.Gone -> stringResource(R.string.adguard_device_error_gone)
        else -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(notice.error))
    }
    is AdGuardProtectionNotice.ChosenGone -> stringResource(R.string.adguard_servers_chosen_gone, notice.nowConfigured)
    AdGuardProtectionNotice.Unsure -> stringResource(R.string.adguard_home_change_unsure)
}

@Preview(name = "AdGuard Home · switch the account off · light", showBackground = true)
@Preview(name = "AdGuard Home · switch the account off · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AccountOffDialogPreview() = AdnsTheme { Surface { AccountOffDialog({}, {}) } }
