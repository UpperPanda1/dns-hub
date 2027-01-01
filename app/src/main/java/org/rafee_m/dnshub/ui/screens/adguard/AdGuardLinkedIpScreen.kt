package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardDdns
import org.rafee_m.dnshub.data.adguard.device.AdGuardIpLink
import org.rafee_m.dnshub.data.adguard.device.AdGuardLinkedDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkAction
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkStatus
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkedIpUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkedIpViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

/** What the page can do. */
class AdGuardLinkedIpActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onLink: () -> Unit = {},
    val onUnlink: () -> Unit = {},
    val onCopy: (String) -> Unit = {},
    /** Copies without showing the link in Android's clipboard preview. */
    val onCopySecret: (AdGuardSecretAddress) -> Unit = {},
    val onEditDdns: () -> Unit = {},
    val onUpdateDdns: () -> Unit = {},
    val onRemoveDdns: () -> Unit = {},
)

/**
 * A device → *Linked IPv4 address* (plan 2026-12-31-adguard-linked-ip): the only way to filter a TV, console or router that takes nothing but a plain
 * DNS address. AdGuard recognizes it by the address of the home connection.
 *
 * In the order of what has to be done: link the address, enter the DNS servers on the TV, and, for a home whose address changes, a DDNS name.
 */
@Composable
fun AdGuardLinkedIpScreen(deviceId: String, onBack: () -> Unit) {
    val viewModel: AdGuardLinkedIpViewModel = viewModel(factory = AdGuardLinkedIpViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copied = stringResource(R.string.copied_to_clipboard)
    LaunchedEffect(viewModel, deviceId) { viewModel.open(deviceId) }
    DisposableEffect(viewModel, context) {
        // Not when Android only builds the page again, as after turning the phone.
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) viewModel.pageLeft() }
    }
    val notice = state.notice?.let { linkNoticeText(it) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        try {
            snackbar.showSnackbar(notice)
        } finally {
            viewModel.consumeNotice()
        }
    }
    AdGuardLinkedIpContent(
        state = state,
        snackbarHostState = snackbar,
        actions = AdGuardLinkedIpActions(
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onLink = viewModel::link,
            onUnlink = viewModel::askUnlink,
            onCopy = { text ->
                clipboard.setText(AnnotatedString(text))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            },
            onCopySecret = { link ->
                copySecret(context, link)
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            },
            onEditDdns = viewModel::editDdns,
            onUpdateDdns = viewModel::updateDdns,
            onRemoveDdns = viewModel::askRemoveDdns,
        ),
    )
    state.question?.let { AdGuardLinkQuestionDialog(it, state, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss) }
    state.ddnsForm?.let { form ->
        AdGuardDdnsDialog(form, state, onText = viewModel::setDdnsText, onSave = viewModel::saveDdns, onDismiss = viewModel::dismissDdns)
    }
}

@Composable
internal fun AdGuardLinkedIpContent(
    state: AdGuardLinkedIpUiState,
    actions: AdGuardLinkedIpActions,
    snackbarHostState: SnackbarHostState? = null,
) = SettingsScreenScaffold(
    onBack = actions.onBack,
    title = stringResource(R.string.adguard_link_title),
    description = state.device?.name.orEmpty(),
    refreshing = state.refreshing,
    onRefresh = actions.onRefresh,
    snackbarHostState = snackbarHostState,
) {
    item(key = "what") {
        Text(
            text = stringResource(R.string.adguard_link_what),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
        )
    }
    adGuardLoadStateItems(state.loading, state.error, onRetry = actions.onRefresh, onSignInAgain = actions.onRefresh)
    if (state.gone) item(key = "gone") { AdGuardNoticeCard(stringResource(R.string.adguard_device_gone), Icons.Filled.Info) }
    val device = state.device
    val status = state.status
    if (device != null && status != null) linkedIpItems(state, device, status, actions)
}

private fun LazyListScope.linkedIpItems(
    state: AdGuardLinkedIpUiState,
    device: AdGuardLinkedDevice,
    status: AdGuardLinkStatus,
    actions: AdGuardLinkedIpActions,
) {
    val idle = state.working == null
    if (state.closed) item(key = "closed") { AdGuardNoticeCard(stringResource(R.string.adguard_link_closed), Icons.Filled.Warning) }
    item(key = "address") { StatusCard(status, state.working == AdGuardLinkAction.Link, state.closed, idle, actions) }
    if (device.dnsServers.isNotEmpty()) {
        item(key = "servers") {
            AdGuardGroup(stringResource(R.string.adguard_link_servers), stringResource(R.string.adguard_link_servers_description)) {
                device.dnsServers.forEachIndexed { index, address ->
                    AdGuardAddressRow(
                        label = stringResource(R.string.adguard_link_server, index + 1),
                        value = address,
                        position = segmentPosition(index, device.dnsServers.size),
                        onCopy = actions.onCopy,
                    )
                }
            }
        }
    }
    if (device.ddnsId != null || device.ddnsLink != null) item(key = "ddns") { DdnsGroup(state, device, idle, actions) }
    device.link?.let { link ->
        item(key = "scripts") {
            AdGuardGroup(stringResource(R.string.adguard_link_advanced)) {
                ResourceSettingRow(
                    title = stringResource(R.string.adguard_link_copy),
                    description = stringResource(R.string.adguard_link_copy_description),
                    trailing = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    alignment = Alignment.CenterVertically,
                    onClick = { actions.onCopySecret(link.forScripts()) },
                )
            }
        }
    }
    if (device.address != null) {
        item(key = "unlink") {
            AdGuardGroup(stringResource(R.string.adguard_device_actions_title)) {
                AdGuardIrreversibleRow(
                    title = stringResource(R.string.adguard_link_unlink),
                    icon = Icons.Filled.LinkOff,
                    position = SegmentPosition.Single,
                    enabled = idle,
                    onClick = actions.onUnlink,
                )
            }
        }
    }
}

/** What is linked, where this phone is now, and the one button that fits; written like the phone's card on the device's page. */
@Composable
private fun StatusCard(status: AdGuardLinkStatus, linking: Boolean, closed: Boolean, idle: Boolean, actions: AdGuardLinkedIpActions) {
    val colors = MaterialTheme.colorScheme
    // A tick would say that all is well, and with "Deny other protocols" it isn't.
    val fine = status is AdGuardLinkStatus.LinkedHere && !closed
    Column(Modifier.padding(bottom = 20.dp)) {
        ExpressiveCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (fine) Icons.Filled.CheckCircle else Icons.Filled.Info,
                        contentDescription = null,
                        tint = if (fine) colors.primary else colors.onSurfaceVariant,
                    )
                    Text(linkStatusText(status), style = MaterialTheme.typography.bodyMedium)
                }
                when (status) {
                    is AdGuardLinkStatus.CanLink -> PhoneButton(
                        label = stringResource(if (linking) R.string.adguard_link_linking else R.string.adguard_link_action, status.address),
                        enabled = idle,
                        onClick = actions.onLink,
                    )
                    is AdGuardLinkStatus.AddressUnknown, is AdGuardLinkStatus.NotHome, is AdGuardLinkStatus.OtherAccount ->
                        PhoneButton(stringResource(R.string.retry), idle, actions.onRefresh)
                    is AdGuardLinkStatus.LinkedHere, AdGuardLinkStatus.NoLink -> Unit
                }
            }
        }
    }
}

@Composable
internal fun linkStatusText(status: AdGuardLinkStatus): String {
    @Composable
    fun after(linked: String?, text: String) =
        (linked?.let { stringResource(R.string.adguard_link_linked, it) } ?: stringResource(R.string.adguard_link_none)) + " " + text
    return when (status) {
        AdGuardLinkStatus.NoLink -> stringResource(R.string.adguard_link_no_link)
        is AdGuardLinkStatus.LinkedHere -> stringResource(R.string.adguard_link_here, status.address)
        is AdGuardLinkStatus.AddressUnknown -> after(status.linked, stringResource(R.string.adguard_link_unknown))
        is AdGuardLinkStatus.CanLink -> after(
            status.linked,
            stringResource(if (status.linked == null) R.string.adguard_link_free else R.string.adguard_link_changed, status.address),
        )
        is AdGuardLinkStatus.OtherAccount -> after(status.linked, stringResource(R.string.adguard_link_other_account, status.address))
        is AdGuardLinkStatus.NotHome -> after(status.linked, stringResource(R.string.adguard_link_not_home, status.address))
    }
}

@Composable
private fun DdnsGroup(state: AdGuardLinkedIpUiState, device: AdGuardLinkedDevice, idle: Boolean, actions: AdGuardLinkedIpActions) {
    AdGuardGroup(stringResource(R.string.adguard_ddns), stringResource(R.string.adguard_ddns_description)) {
        val chevron: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
        if (device.ddnsId == null) {
            NavigationSettingRow(
                title = stringResource(R.string.adguard_ddns_configure),
                description = stringResource(R.string.adguard_ddns_configure_description),
                trailing = chevron,
                enabled = idle,
                onClick = actions.onEditDdns,
            )
            return@AdGuardGroup
        }
        NavigationSettingRow(
            title = stringResource(R.string.adguard_ddns_hostname),
            description = state.ddns?.let { ddnsText(it) } ?: stringResource(R.string.adguard_advanced_unknown),
            position = SegmentPosition.First,
            trailing = if (device.ddnsLink == null) null else chevron,
            enabled = idle && device.ddnsLink != null,
            onClick = actions.onEditDdns,
        )
        ResourceSettingRow(
            title = stringResource(R.string.adguard_ddns_fetch),
            description = stringResource(
                if (state.working == AdGuardLinkAction.UpdateDdns) R.string.adguard_ddns_fetching else R.string.adguard_ddns_fetch_description,
            ),
            position = SegmentPosition.Middle,
            enabled = idle,
            alignment = Alignment.CenterVertically,
            onClick = actions.onUpdateDdns,
        )
        AdGuardIrreversibleRow(
            title = stringResource(R.string.adguard_ddns_remove),
            icon = Icons.Filled.Delete,
            position = SegmentPosition.Last,
            enabled = idle,
            onClick = actions.onRemoveDdns,
        )
    }
}

@Composable
private fun ddnsText(ddns: AdGuardDdns): String = listOfNotNull(
    ddns.name,
    when {
        ddns.failed -> stringResource(R.string.adguard_ddns_failed)
        ddns.updatedMillis != null -> stringResource(R.string.adguard_ddns_updated, relativeTime(ddns.updatedMillis))
        else -> null
    },
).joinToString("\n")

@Composable
private fun linkNoticeText(notice: AdGuardLinkNotice): String = when (notice) {
    is AdGuardLinkNotice.Linked -> stringResource(R.string.adguard_link_done, notice.address)
    AdGuardLinkNotice.Unlinked -> stringResource(R.string.adguard_link_unlinked)
    is AdGuardLinkNotice.DdnsSet -> stringResource(R.string.adguard_ddns_saved, notice.name)
    AdGuardLinkNotice.DdnsUpdated -> stringResource(R.string.adguard_ddns_fetched)
    AdGuardLinkNotice.DdnsNotUpdated -> stringResource(R.string.adguard_ddns_failed)
    AdGuardLinkNotice.DdnsRemoved -> stringResource(R.string.adguard_ddns_removed)
    AdGuardLinkNotice.DdnsRefused -> stringResource(R.string.adguard_ddns_refused)
    AdGuardLinkNotice.NotConfirmed -> stringResource(R.string.adguard_home_change_unsure)
    AdGuardLinkNotice.Refused -> stringResource(R.string.adguard_link_refused)
    is AdGuardLinkNotice.Failed -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(notice.error))
}

// --- Previews (not seen on a phone) ---

internal val previewLinkedDevice = AdGuardLinkedDevice(
    id = "d1", name = "Living room TV", address = null, link = AdGuardIpLink("d1", "t"), ddnsLink = AdGuardIpLink("d1", "t"), ddnsId = null,
    dnsServers = listOf("94.140.14.49", "94.140.14.59"), dohPasswordOnly = false,
)

private val previewHere = AdGuardConnection("203.0.113.7", AdGuardAddressUse.Free)

@Composable
private fun PreviewPage(state: AdGuardLinkedIpUiState) = AdnsTheme { AdGuardLinkedIpContent(state, AdGuardLinkedIpActions()) }

@Preview(name = "Linked IP · nothing linked · light", heightDp = 900)
@Preview(name = "Linked IP · nothing linked · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLinkedIpFreePreview() = PreviewPage(AdGuardLinkedIpUiState(device = previewLinkedDevice, connection = previewHere))

@Preview(name = "Linked IP · linked, with DDNS · light", heightDp = 1100)
@Preview(name = "Linked IP · linked, with DDNS · 200 % font", heightDp = 2000, widthDp = 360, fontScale = 2f)
@Composable
private fun AdGuardLinkedIpLinkedPreview() = PreviewPage(
    AdGuardLinkedIpUiState(
        device = previewLinkedDevice.copy(address = "203.0.113.7", ddnsId = 1),
        connection = previewHere.copy(use = AdGuardAddressUse.ThisDevice),
        ddns = AdGuardDdns("home.example.org", System.currentTimeMillis() - 600_000, failed = false),
    ),
)

@Preview(name = "Linked IP · another address, only with a password · dark", heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLinkedIpClosedPreview() = PreviewPage(
    AdGuardLinkedIpUiState(device = previewLinkedDevice.copy(address = "198.51.100.4", dohPasswordOnly = true), connection = previewHere),
)
