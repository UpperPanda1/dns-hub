package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDohChange
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDohQuestion

/** What the group can do; part of [AdGuardDeviceActions]. */
class AdGuardDohActions(
    val onPassword: (Boolean) -> Unit = {},
    val onDenyOthers: (Boolean) -> Unit = {},
    val onAskNewPassword: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    /** Copies without showing the address in Android's clipboard preview. */
    val onCopy: (AdGuardSecretAddress) -> Unit = {},
    val onShare: (AdGuardSecretAddress) -> Unit = {},
)

/**
 * "DNS-over-HTTPS with authentication" of the website's device page (plan 2026-12-26-adguard-device-extras, Task 4): an address with a
 * password in it, a new password, and "Deny other protocols".
 *
 * The website promises that other protocols are blocked and old addresses disconnected. Measured, both stay online **without
 * filtering**, so the words here are ours.
 */
@Composable
internal fun AdGuardDohPasswordGroup(state: AdGuardDeviceUiState, actions: AdGuardDohActions) {
    val on = state.dohPasswordSwitch
    val address = state.detail?.dohWithPassword?.takeIf { on == true }
    val idle = state.working == null
    val rows = if (address == null) 1 else 4
    AdGuardGroup(stringResource(R.string.adguard_doh_title), stringResource(R.string.adguard_doh_description)) {
        ToggleSettingRow(
            title = stringResource(R.string.adguard_doh_use),
            // An unknown switch looks like "off", so it has to say that it isn't known.
            description = stringResource(R.string.adguard_advanced_unknown).takeIf { on == null || (on && address == null && idle) },
            checked = on == true,
            position = segmentPosition(0, rows),
            enabled = idle && on != null,
            saving = state.dohChange == AdGuardDohChange.PasswordOn || state.dohChange == AdGuardDohChange.PasswordOff,
            toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
            onCheckedChange = actions.onPassword,
        )
        if (address != null) {
            SecretAddressRow(address, segmentPosition(1, rows), actions)
            NavigationSettingRow(
                title = stringResource(R.string.adguard_doh_new),
                description = stringResource(R.string.adguard_doh_new_description),
                position = segmentPosition(2, rows),
                enabled = idle,
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                onClick = actions.onAskNewPassword,
            )
            DenyOthersRow(state, segmentPosition(3, rows), actions.onDenyOthers)
        }
    }
}

/**
 * The address stays hidden until a tap shows it. That it is shown is kept only while this page is on screen (`remember`, not
 * `rememberSaveable`: that one is written to a file with the app's state), and a new address starts hidden again.
 */
@Composable
private fun SecretAddressRow(address: AdGuardSecretAddress, position: SegmentPosition, actions: AdGuardDohActions) {
    var shown by remember(address) { mutableStateOf(false) }
    ResourceSettingRow(
        title = stringResource(R.string.adguard_doh_address),
        description = if (shown) address.reveal() else stringResource(R.string.adguard_doh_show),
        position = position,
        alignment = Alignment.CenterVertically,
        trailing = {
            if (shown) {
                Row {
                    IconButton(onClick = { actions.onCopy(address) }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy))
                    }
                    IconButton(onClick = { actions.onShare(address) }) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.adguard_share))
                    }
                }
            } else {
                Icon(Icons.Filled.Visibility, contentDescription = null)
            }
        },
        onClick = { shown = !shown },
    )
}

@Composable
private fun DenyOthersRow(state: AdGuardDeviceUiState, position: SegmentPosition, onChange: (Boolean) -> Unit) {
    val on = state.denyOthersSwitch
    val thisPhone = state.phoneUse == AdGuardPhoneDeviceUse.ThisDevice
    ToggleSettingRow(
        title = stringResource(R.string.adguard_doh_deny),
        description = stringResource(
            when {
                on == null -> R.string.adguard_advanced_unknown
                on -> R.string.adguard_doh_deny_on
                thisPhone -> R.string.adguard_doh_deny_this_phone
                else -> R.string.adguard_doh_deny_off
            },
        ),
        checked = on == true,
        position = position,
        // Switching it off is always possible, also for this phone's device: that is the way back.
        enabled = state.working == null && (on == true || state.canDenyOthers),
        saving = state.dohChange == AdGuardDohChange.DenyOthers || state.dohChange == AdGuardDohChange.AllowOthers,
        toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
        onCheckedChange = onChange,
    )
}

/** Both can leave a device online without any filtering, and nobody gets an error: that is what the question says. */
@Composable
internal fun AdGuardDohQuestionDialog(question: AdGuardDohQuestion, actions: AdGuardDohActions) = when (question) {
    AdGuardDohQuestion.NewPassword -> DestructiveConfirmationDialog(
        title = stringResource(R.string.adguard_doh_new_title),
        body = stringResource(R.string.adguard_doh_new_body),
        confirmLabel = stringResource(R.string.adguard_doh_new_confirm),
        onConfirm = actions.onConfirm,
        onDismiss = actions.onDismiss,
    )
    AdGuardDohQuestion.DenyOthers -> DestructiveConfirmationDialog(
        title = stringResource(R.string.adguard_doh_deny_title),
        body = stringResource(R.string.adguard_doh_deny_body),
        confirmLabel = stringResource(R.string.adguard_doh_deny_confirm),
        onConfirm = actions.onConfirm,
        onDismiss = actions.onDismiss,
    )
}
