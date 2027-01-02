package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.res.Configuration
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.device.AdGuardDedicatedAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneLine
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneLine
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceAction
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceActionError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceEdit
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceField
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDohQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPhoneSetting

/** What the device page can do; one object instead of ten lambda parameters (state hoisting, CLAUDE.md §9). */
class AdGuardDeviceActions(
    val onRefresh: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onProtectionChange: (Boolean) -> Unit = {},
    val onUseOnThisPhone: () -> Unit = {},
    val onOpenActivation: () -> Unit = {},
    val onOpenHome: () -> Unit = {},
    val onAllowOtherProtocols: () -> Unit = {},
    val onOpenLogs: () -> Unit = {},
    val doh: AdGuardDohActions = AdGuardDohActions(),
    val onSetUp: () -> Unit = {},
    val onStartEdit: (AdGuardDeviceField) -> Unit = {},
    val onEditName: (String) -> Unit = {},
    val onEditType: (AdGuardDeviceType) -> Unit = {},
    val onEditServer: (String) -> Unit = {},
    val onConfirmEdit: () -> Unit = {},
    val onDismissEdit: () -> Unit = {},
    val onClear: (AdGuardClearWhat) -> Unit = {},
    val onOpenWebsite: () -> Unit = {},
    val onOpenLinkedIp: () -> Unit = {},
    val onTest: () -> Unit = {},
    val onAskRemove: () -> Unit = {},
    val onConfirmRemove: () -> Unit = {},
    val onDismissRemove: () -> Unit = {},
    val onCopy: (String) -> Unit = {},
)

/**
 * Settings → Devices → a device: the AdGuard website's *Device settings* page, section by section (screens design
 * §7.11; plan 2026-12-13 Task 4c): the protection switch; **Use on this phone** (our Android part, right under it);
 * type, name and server; connection information; the encrypted and plain addresses (a tap copies one); Remove device.
 *
 * @param canControlPrivateDns DNS Hub may write Android's Private DNS (Shizuku/ADB permission). Without it "Use on this
 *   phone" becomes a way to the Activation page, as NextDNS's profile row hides its button then.
 * @param privateDnsOn Android uses the phone's Private DNS choice right now; `null` in dashboard-only mode, where the app doesn't manage it.
 * @param onOpenHome shows Home, where the switch for Private DNS is; Back returns here.
 * @param onOpenLogs shows the Logs tab, whose filter is set already.
 * @param onOpenLinkedIp opens this device's "Linked IPv4 address"; Back returns here.
 * @param onOpenProfile opens this device's "Profile for Apple devices"; Back returns here.
 * @param onRemoved called once after "Remove device" worked: the router goes back to the list.
 * @param addedName set when the device was just added on the Devices page: "<name> added" is shown once.
 */
@Composable
fun AdGuardDeviceScreen(
    deviceId: String,
    canControlPrivateDns: Boolean,
    privateDnsOn: Boolean?,
    onBack: () -> Unit,
    onRemoved: () -> Unit,
    onSignInAgain: (AccountId) -> Unit,
    onOpenActivation: () -> Unit,
    onOpenHome: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenLinkedIp: () -> Unit,
    onOpenProfile: () -> Unit,
    addedName: String? = null,
    onAddedShown: () -> Unit = {},
) {
    val viewModel: AdGuardDeviceViewModel = viewModel(factory = AdGuardDeviceViewModel.Factory)
    // The Logs tab's own ViewModel: same key, same owner (the activity).
    val logs: AdGuardLogsViewModel = viewModel(key = ADGUARD_LOGS_KEY, factory = AdGuardLogsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val clear = adGuardClearViewModel("device")
    AdGuardClearHost(clear, snackbarHostState, onCleared = viewModel::refresh)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val copiedMessage = stringResource(R.string.copied_to_clipboard)
    LaunchedEffect(viewModel, deviceId) { viewModel.open(deviceId) }
    LaunchedEffect(state.removed) { if (state.removed) onRemoved() }

    // Just added on the Devices page: say so once here, where the user landed.
    val addedMessage = addedName?.let { stringResource(R.string.adguard_device_added, it) }
    LaunchedEffect(addedMessage) {
        if (addedMessage == null) return@LaunchedEffect
        onAddedShown()
        snackbarHostState.showSnackbar(addedMessage)
    }

    val noticeText = state.notice?.let { noticeText(it, state.detail?.device?.name.orEmpty()) }
    LaunchedEffect(noticeText) {
        if (noticeText == null) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(noticeText)
        } finally {
            viewModel.consumeNotice()
        }
    }

    var settingUp by rememberSaveable(deviceId) { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val linksInApp = state.account?.hasAdGuardWebApi == true
    state.detail?.takeIf { settingUp && !state.closedToPrivateDns }?.let { detail ->
        AdGuardSetUpSheet(
            detail = detail,
            dedicated = state.dedicated,
            actions = AdGuardSetUpActions(
                onCopy = { text ->
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
                },
                onShare = { text -> shareText(context, text) },
                onProfile = {
                    settingUp = false
                    onOpenProfile()
                },
                onGuide = { uriHandler.openUri(detail.device.type.guideUrl()) },
                onLinkedIp = {
                    settingUp = false
                    if (linksInApp) onOpenLinkedIp() else uriHandler.openUri(adGuardDeviceUrl(detail.device.id, detail.device.serverId.orEmpty()))
                },
            ),
            linksInApp = linksInApp,
            onDismiss = { settingUp = false },
        )
    }

    state.lockout?.let { question ->
        AdGuardPhoneLockoutDialog(
            server = state.serverName,
            certain = question.certain,
            byCategory = question.byCategory,
            onConfirm = viewModel::confirmLockout,
            onDismiss = viewModel::dismissLockout,
        )
    }

    AdGuardDeviceContent(
        state = state,
        canControlPrivateDns = canControlPrivateDns,
        privateDnsOn = privateDnsOn,
        snackbarHostState = snackbarHostState,
        actions = AdGuardDeviceActions(
            onRefresh = viewModel::refresh,
            onSignInAgain = { state.account?.id?.let(onSignInAgain) },
            onBack = onBack,
            onProtectionChange = viewModel::setProtection,
            onUseOnThisPhone = viewModel::useOnThisPhone,
            onOpenActivation = onOpenActivation,
            onOpenHome = onOpenHome,
            onAllowOtherProtocols = viewModel::allowOtherProtocols,
            onOpenLogs = {
                viewModel.state.value.logFilter?.let { filter ->
                    logs.show(filter)
                    onOpenLogs()
                }
            },
            onSetUp = { settingUp = true },
            doh = AdGuardDohActions(
                onPassword = viewModel::setDohPassword,
                onDenyOthers = viewModel::setDenyOthers,
                onAskNewPassword = viewModel::askNewPassword,
                onConfirm = viewModel::confirmDoh,
                onDismiss = viewModel::dismissDoh,
                onCopy = { address ->
                    copySecret(context, address)
                    Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
                },
                onShare = { address -> shareText(context, address.reveal()) },
            ),
            onStartEdit = viewModel::startEdit,
            onEditName = viewModel::setEditName,
            onEditType = viewModel::setEditType,
            onEditServer = viewModel::setEditServer,
            onConfirmEdit = viewModel::confirmEdit,
            onDismissEdit = viewModel::dismissEdit,
            onClear = { what ->
                viewModel.state.value.detail?.device?.let { clear.ask(what, AdGuardClearScope.Device(it.id, it.name)) }
            },
            onOpenWebsite = {
                viewModel.state.value.detail?.device?.let { uriHandler.openUri(adGuardDeviceUrl(it.id, it.serverId.orEmpty())) }
            },
            onOpenLinkedIp = onOpenLinkedIp,
            // The page says something about the device it is opened on: here for this phone, sent there for any other.
            onTest = {
                if (viewModel.state.value.phoneUse == AdGuardPhoneDeviceUse.ThisDevice) uriHandler.openUri(ADGUARD_TEST_URL) else shareText(context, ADGUARD_TEST_URL)
            },
            onAskRemove = viewModel::askRemove,
            onConfirmRemove = viewModel::confirmRemove,
            onDismissRemove = viewModel::dismissRemove,
            // As the NextDNS Setup page copies its addresses (SetupScreen): the clipboard, then a short toast.
            onCopy = { text ->
                clipboard.setText(AnnotatedString(text))
                Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
            },
        ),
    )
}

@Composable
fun AdGuardDeviceContent(
    state: AdGuardDeviceUiState,
    canControlPrivateDns: Boolean,
    privateDnsOn: Boolean?,
    actions: AdGuardDeviceActions,
    snackbarHostState: SnackbarHostState? = null,
) {
    val detail = state.detail
    SettingsScreenScaffold(
        onBack = actions.onBack,
        title = detail?.device?.name ?: stringResource(R.string.adguard_device_settings_title),
        description = state.serverName?.let { stringResource(R.string.adguard_devices_server, it) }.orEmpty(),
        refreshing = state.refreshing,
        onRefresh = actions.onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        loadStateItems(state, actions)
        if (state.gone) item { Notice(stringResource(R.string.adguard_device_gone), Icons.Filled.Info) }
        if (detail != null) deviceItems(state, detail, canControlPrivateDns, privateDnsOn, actions)
    }

    state.edit?.let { edit -> EditDialog(edit, state.servers, actions) }
    state.dohQuestion?.let { question -> AdGuardDohQuestionDialog(question, actions.doh) }
    if (state.confirmingRemove && detail != null) {
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_remove_device),
            body = listOfNotNull(
                stringResource(R.string.adguard_remove_device_body, state.serverName.orEmpty()),
                // This phone is set up in the app, any other device by hand: only there something is left behind (W6).
                stringResource(
                    if (state.phoneUse == AdGuardPhoneDeviceUse.ThisDevice) R.string.adguard_remove_device_this_phone else R.string.adguard_remove_device_clean_up,
                ),
                stringResource(R.string.adguard_remove_device_by_link).takeIf { detail.device.addedByLink },
            ).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.adguard_remove_device),
            submitting = state.working == AdGuardDeviceAction.Remove,
            onConfirm = actions.onConfirmRemove,
            onDismiss = actions.onDismissRemove,
        )
    }
}

private fun LazyListScope.deviceItems(
    state: AdGuardDeviceUiState,
    detail: AdGuardDeviceDetail,
    canControlPrivateDns: Boolean,
    privateDnsOn: Boolean?,
    actions: AdGuardDeviceActions,
) {
    val device = detail.device
    val idle = state.working == null
    item(key = "protection") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(
                    when {
                        state.isProtected -> R.string.adguard_protection_enabled
                        device.protectionEnabled == true -> R.string.adguard_device_switched_on
                        device.protectionEnabled == false -> R.string.adguard_protection_disabled
                        else -> R.string.adguard_device_protection_unknown
                    },
                ),
                // AdGuard says "enabled" for a device whose server or account is off.
                // First what no switch can change, as on Home.
                description = state.usedUpUntil?.let { stringResource(R.string.adguard_device_used_up, adGuardDay(it)) } ?: when (state.overruledBy) {
                    AdGuardProtectionTarget.Account -> stringResource(R.string.adguard_device_overruled_account)
                    is AdGuardProtectionTarget.Server ->
                        stringResource(R.string.adguard_device_overruled_server, state.serverName.orEmpty())
                    is AdGuardProtectionTarget.Device, null -> null
                },
                checked = state.protectionSwitch == true,
                enabled = idle && device.protectionEnabled != null,
                saving = state.working == AdGuardDeviceAction.Protection,
                toggle = { value, onChange -> Switch(checked = value, onCheckedChange = onChange) },
                onCheckedChange = actions.onProtectionChange,
            )
        }
    }
    item(key = "phone") {
        PhoneCard(state, canControlPrivateDns, privateDnsOn, actions)
    }
    // This phone is set up by the card above, a device added by a link by its link.
    if (state.phoneUse != AdGuardPhoneDeviceUse.ThisDevice && !device.addedByLink) {
        item(key = "set up") {
            Column(Modifier.padding(bottom = 20.dp)) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_set_up),
                    description = stringResource(
                        when {
                            state.closedToPrivateDns -> R.string.adguard_set_up_closed
                            // Never used, perhaps added a minute ago, isn't the same as no longer used.
                            state.silent && state.lastActivityMillis == null -> R.string.adguard_set_up_unused
                            state.silent -> R.string.adguard_set_up_silent
                            else -> R.string.adguard_set_up_description
                        },
                    ),
                    enabled = !state.closedToPrivateDns,
                    leading = { Icon(Icons.Filled.DevicesOther, contentDescription = null) },
                    trailing = { Chevron() },
                    onClick = actions.onSetUp,
                )
            }
        }
    }
    item(key = "device") {
        AdGuardGroup(
            stringResource(R.string.adguard_device_section_device),
            stringResource(R.string.adguard_device_by_link_fixed).takeIf { device.addedByLink },
        ) {
            val rows = 2 + if (state.canMove) 1 else 0
            // The arrow says "opens something": not where AdGuard allows no change.
            val opens: (@Composable () -> Unit)? = if (device.addedByLink) null else ({ Chevron() })
            NavigationSettingRow(
                title = stringResource(R.string.adguard_device_type),
                description = typeLabel(device.type),
                leading = { Icon(device.type.icon(), contentDescription = null) },
                trailing = opens,
                enabled = idle && !device.addedByLink,
                position = segmentPosition(0, rows),
                onClick = { actions.onStartEdit(AdGuardDeviceField.Type) },
            )
            NavigationSettingRow(
                title = stringResource(R.string.adguard_device_name),
                description = device.name,
                trailing = { Chevron() },
                enabled = idle,
                position = segmentPosition(1, rows),
                onClick = { actions.onStartEdit(AdGuardDeviceField.Name) },
            )
            if (state.canMove) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_device_server),
                    description = state.serverName,
                    trailing = opens,
                    enabled = idle && !device.addedByLink,
                    position = segmentPosition(2, rows),
                    onClick = { actions.onStartEdit(AdGuardDeviceField.Server) },
                )
            }
        }
    }
    if (state.activityKnown || state.counts != null) item(key = "connection") { ConnectionInformation(state, actions.onOpenLogs, actions.onTest) }
    item(key = "encrypted") {
        val addresses = listOfNotNull(
            device.privateDnsHost?.let { stringResource(R.string.adguard_device_private_dns_hostname) to it.ascii },
            detail.addresses.dnsOverTls?.let { stringResource(R.string.adguard_dns_over_tls) to it },
            detail.addresses.dnsOverHttps?.let { stringResource(R.string.adguard_dns_over_https) to it },
            detail.addresses.dnsOverQuic?.let { stringResource(R.string.adguard_dns_over_quic) to it },
        )
        if (addresses.isNotEmpty()) {
            AdGuardGroup(
                stringResource(R.string.adguard_device_encrypted_title),
                // AdGuard's sentence promises filtering, which these addresses don't give then.
                stringResource(if (state.closedToPrivateDns) R.string.adguard_device_encrypted_closed else R.string.adguard_device_encrypted_description),
            ) {
                addresses.forEachIndexed { index, (label, value) ->
                    AdGuardAddressRow(label, value, segmentPosition(index, addresses.size), actions.onCopy)
                }
            }
        }
    }
    if (state.offersDohPassword) item(key = "doh password") { AdGuardDohPasswordGroup(state, actions.doh) }
    item(key = "plain") { PlainAddresses(state, actions) }
    item(key = "actions") {
        AdGuardGroup(stringResource(R.string.adguard_device_actions_title)) {
            if (state.account?.hasAdGuardWebApi == true) {
                AdGuardClearRow(AdGuardClearWhat.Logs, SegmentPosition.First, idle, onClick = { actions.onClear(AdGuardClearWhat.Logs) })
                AdGuardClearRow(AdGuardClearWhat.Statistics, SegmentPosition.Middle, idle, onClick = { actions.onClear(AdGuardClearWhat.Statistics) })
            } else {
                AdGuardClearOnWebsiteRow(stringResource(R.string.adguard_clear_both), SegmentPosition.First, onClick = actions.onOpenWebsite)
            }
            AdGuardIrreversibleRow(
                title = stringResource(R.string.adguard_remove_device),
                icon = Icons.Filled.Delete,
                position = SegmentPosition.Last,
                enabled = idle,
                onClick = actions.onAskRemove,
            )
        }
    }
}

/**
 * "Use on this phone", our Android touch: written like NextDNS's `PhoneProfileUseRow` (one line when this phone
 * uses the device; else a line and a full-width button, disabled while it runs, so two taps apply once).
 */
@Composable
private fun PhoneCard(state: AdGuardDeviceUiState, canControlPrivateDns: Boolean, privateDnsOn: Boolean?, actions: AdGuardDeviceActions) {
    val line = adGuardPhoneLine(
        thisDevice = state.phoneUse == AdGuardPhoneDeviceUse.ThisDevice,
        privateDnsOn = privateDnsOn,
        closed = state.closedToPrivateDns,
        hasHostname = state.detail?.device?.privateDnsHost != null,
        canControlPrivateDns = canControlPrivateDns,
    )
    Column(Modifier.padding(bottom = 20.dp)) {
        ExpressiveCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (line) {
                            AdGuardPhoneLine.UsesItClosed, AdGuardPhoneLine.NotOn -> Icons.Filled.Warning
                            AdGuardPhoneLine.UsesIt -> Icons.Filled.CheckCircle
                            else -> Icons.Filled.Info
                        },
                        contentDescription = null,
                        tint = when (line) {
                            AdGuardPhoneLine.UsesItClosed, AdGuardPhoneLine.NotOn -> MaterialTheme.colorScheme.error
                            AdGuardPhoneLine.UsesIt -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(stringResource(line.text), style = MaterialTheme.typography.bodyMedium)
                }
                when (line) {
                    // First things first: pointing the phone at a device that doesn't recognise it would leave it unfiltered.
                    AdGuardPhoneLine.UsesItClosed, AdGuardPhoneLine.Closed ->
                        PhoneButton(R.string.adguard_device_allow_others, state.working == null, actions.onAllowOtherProtocols)
                    AdGuardPhoneLine.NotOn -> PhoneButton(R.string.open_home, enabled = true, actions.onOpenHome)
                    AdGuardPhoneLine.NeedsPermission ->
                        PhoneButton(R.string.adguard_device_phone_allow, !state.applyingPhone, actions.onOpenActivation)
                    AdGuardPhoneLine.UsesOther -> PhoneButton(R.string.use_on_this_phone, !state.applyingPhone, actions.onUseOnThisPhone)
                    AdGuardPhoneLine.UsesIt, AdGuardPhoneLine.Chosen, AdGuardPhoneLine.NoHostname -> Unit
                }
            }
        }
    }
}

private val AdGuardPhoneLine.text: Int
    @StringRes get() = when (this) {
        AdGuardPhoneLine.UsesItClosed -> R.string.adguard_device_phone_closed
        AdGuardPhoneLine.UsesIt -> R.string.adguard_device_phone_uses_it
        AdGuardPhoneLine.NotOn -> R.string.phone_choice_not_on
        AdGuardPhoneLine.Chosen -> R.string.phone_choice_unknown
        AdGuardPhoneLine.NoHostname -> R.string.adguard_device_phone_no_hostname
        AdGuardPhoneLine.Closed -> R.string.adguard_device_closed
        AdGuardPhoneLine.NeedsPermission -> R.string.adguard_device_phone_needs_permission
        AdGuardPhoneLine.UsesOther -> R.string.adguard_device_phone_uses_other
    }

@Composable
private fun PhoneButton(@StringRes label: Int, enabled: Boolean, onClick: () -> Unit) = PhoneButton(stringResource(label), enabled, onClick)

/** The full-width button of a card that says how something stands; also on "Linked IPv4 address". */
@Composable
internal fun PhoneButton(label: String, enabled: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
    shape = RoundedCornerShape(12.dp),
) {
    Text(label, fontWeight = FontWeight.Bold)
}

/** Opened on a device, it says whether AdGuard DNS answers it. The website links it under "Connection information" too (live 2027-01-02). */
private const val ADGUARD_TEST_URL = "https://adguard.com/test.html"

/** The website's "Connection information", and what the device did: its numbers lead to exactly those requests in Logs. */
@Composable
private fun ConnectionInformation(state: AdGuardDeviceUiState, onOpenLogs: () -> Unit, onTest: () -> Unit) {
    val protocol = securedProtocol(state.protocol) ?: stringResource(R.string.adguard_logs_plain).takeIf { isPlainProtocol(state.protocol) }
    val rows = listOf(state.activityKnown, protocol != null, state.counts != null, true).count { it }
    var next = 0
    AdGuardGroup(stringResource(R.string.adguard_device_connection_title)) {
        if (state.activityKnown) {
            ResourceSettingRow(
                title = stringResource(R.string.adguard_device_last_activity),
                description = state.lastActivityMillis?.let { relativeTime(it) } ?: stringResource(
                    if (state.keeping?.counting == null) R.string.adguard_device_no_activity else R.string.adguard_device_activity_not_counted,
                ),
                position = segmentPosition(next++, rows),
            )
        }
        protocol?.let {
            ResourceSettingRow(
                title = stringResource(R.string.adguard_device_protocol),
                description = it,
                position = segmentPosition(next++, rows),
            )
        }
        state.counts?.let { counts ->
            val any = counts.requests > 0
            NavigationSettingRow(
                title = stringResource(R.string.adguard_device_requests),
                description = if (any) blockedOfRequests(counts) else stringResource(R.string.adguard_device_no_requests),
                position = segmentPosition(next++, rows),
                enabled = any,
                trailing = if (any) ({ Chevron() }) else null,
                onClick = onOpenLogs,
            )
        }
        val thisPhone = state.phoneUse == AdGuardPhoneDeviceUse.ThisDevice
        NavigationSettingRow(
            title = stringResource(R.string.adguard_device_test),
            description = stringResource(if (thisPhone) R.string.adguard_device_test_phone else R.string.adguard_device_test_other),
            position = segmentPosition(next, rows),
            trailing = { Icon(if (thisPhone) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Filled.Share, contentDescription = null) },
            onClick = onTest,
        )
    }
}

/** The device's own plain addresses, when they are known, and the way to the address that it shares with the whole home. */
@Composable
private fun PlainAddresses(state: AdGuardDeviceUiState, actions: AdGuardDeviceActions) {
    val dedicated = state.dedicated
    AdGuardGroup(
        stringResource(R.string.adguard_device_plain_title),
        when {
            state.closedToPrivateDns -> stringResource(R.string.adguard_device_plain_closed)
            // It recommends dedicated addresses, and none are shown then.
            dedicated == null -> null
            else -> stringResource(R.string.adguard_device_plain_description)
        },
    ) {
        if (dedicated == null) {
            LinkedIpRow(state, SegmentPosition.Single, actions)
            return@AdGuardGroup
        }
        val ipv4Label = stringResource(R.string.adguard_device_dedicated_ipv4)
        val ipv6Label = stringResource(R.string.adguard_device_dedicated_ipv6)
        val rows = dedicated.ipv4.map { ipv4Label to it } + dedicated.ipv6.map { ipv6Label to it }
        val offset = if (dedicated.ipv4.isEmpty()) 1 else 0
        val total = offset + rows.size + 1
        if (dedicated.ipv4.isEmpty()) {
            ResourceSettingRow(
                title = ipv4Label,
                description = stringResource(R.string.adguard_device_dedicated_ipv4_none),
                position = segmentPosition(0, total),
            )
        }
        rows.forEachIndexed { index, (label, value) ->
            AdGuardAddressRow(label, value, segmentPosition(index + offset, total), actions.onCopy)
        }
        LinkedIpRow(state, SegmentPosition.Last, actions)
    }
}

/** To the page "Linked IPv4 address"; its calls refuse an API key, so that one goes to the website. */
@Composable
private fun LinkedIpRow(state: AdGuardDeviceUiState, position: SegmentPosition, actions: AdGuardDeviceActions) {
    val inApp = state.account?.hasAdGuardWebApi == true
    NavigationSettingRow(
        title = stringResource(R.string.adguard_link_title),
        description = stringResource(if (inApp) R.string.adguard_link_row else R.string.adguard_clear_api_key),
        position = position,
        trailing = if (inApp) ({ Chevron() }) else ({ Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) }),
        onClick = if (inApp) actions.onOpenLinkedIp else actions.onOpenWebsite,
    )
}

@Composable
private fun EditDialog(edit: AdGuardDeviceEdit, servers: List<AdGuardServer>, actions: AdGuardDeviceActions) {
    val title = stringResource(
        when (edit) {
            is AdGuardDeviceEdit.Name -> R.string.adguard_device_name
            is AdGuardDeviceEdit.Type -> R.string.adguard_device_type
            is AdGuardDeviceEdit.Server -> R.string.adguard_device_server
        },
    )
    val mayCutOff = (edit as? AdGuardDeviceEdit.Server)?.takeIf { it.mayCutOff }?.selected
    FormDialog(
        title = title,
        confirmLabel = stringResource(if (mayCutOff == null) R.string.save else R.string.adguard_device_move_anyway),
        submitting = edit.submitting,
        errorMessage = edit.failure?.let { errorText(it) },
        onConfirm = actions.onConfirmEdit,
        onDismiss = actions.onDismissEdit,
    ) {
        when (edit) {
            is AdGuardDeviceEdit.Name -> OutlinedTextField(
                value = edit.text,
                onValueChange = actions.onEditName,
                label = { Text(stringResource(R.string.adguard_device_name)) },
                isError = edit.error != null,
                enabled = !edit.submitting,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    edit.error?.let { error ->
                        Text(
                            when (error) {
                                AdGuardNameError.Required -> stringResource(R.string.adguard_device_name_required)
                                AdGuardNameError.TooLong -> stringResource(R.string.adguard_device_name_too_long)
                            },
                        )
                    }
                },
            )
            is AdGuardDeviceEdit.Type -> ScrollingChoices(
                options = AdGuardDeviceType.entries.map { it to typeLabel(it) },
                selected = edit.selected,
                enabled = !edit.submitting,
                onSelect = actions.onEditType,
            )
            is AdGuardDeviceEdit.Server -> Column(Modifier.verticalScroll(rememberScrollState())) {
                if (mayCutOff != null) {
                    val server = servers.firstOrNull { it.id == mayCutOff }?.name.orEmpty()
                    Text(
                        text = stringResource(R.string.adguard_move_may_cut_off, server) + "\n\n" +
                            stringResource(R.string.adguard_move_way_back),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                AdGuardRadioRows(
                    options = servers.map { AdGuardChoice(it.id, it.name) },
                    selected = edit.selected,
                    enabled = !edit.submitting,
                    onSelect = actions.onEditServer,
                )
            }
        }
    }
}

/** It scrolls, because nine types and a small phone don't fit. */
@Composable
private fun <T> ScrollingChoices(options: List<Pair<T, String>>, selected: T, enabled: Boolean, onSelect: (T) -> Unit) =
    Column(Modifier.verticalScroll(rememberScrollState())) {
        AdGuardRadioRows(options.map { (value, title) -> AdGuardChoice(value, title) }, selected, enabled, onSelect)
    }

/** The first load's spinner, and the error card (with "Sign in" when AdGuard refused the account); as on Devices. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.loadStateItems(state: AdGuardDeviceUiState, actions: AdGuardDeviceActions) {
    if (state.loading) {
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(modifier = Modifier.size(64.dp))
            }
        }
    }
    state.error?.let { error ->
        item {
            Column(Modifier.padding(bottom = 16.dp)) {
                when (error) {
                    AdGuardLoadError.SignedOut -> LoadingError(
                        message = stringResource(R.string.adguard_error_signed_out),
                        onAction = actions.onSignInAgain,
                        actionLabel = stringResource(R.string.sign_in),
                    )
                    AdGuardLoadError.Offline -> LoadingError(
                        message = stringResource(R.string.network_error_please_try_again),
                        onAction = actions.onRefresh,
                    )
                    AdGuardLoadError.Unknown -> LoadingError(
                        message = stringResource(R.string.unknown_error),
                        onAction = actions.onRefresh,
                    )
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String, icon: ImageVector) {
    Column(Modifier.padding(bottom = 16.dp)) {
        ExpressiveCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)

/** "5 minutes ago", "Yesterday"… in the phone's language (`DateUtils`, android.text.format). */
internal fun relativeTime(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun noticeText(notice: AdGuardDeviceNotice, deviceName: String): String = when (notice) {
    AdGuardDeviceNotice.Saved -> stringResource(R.string.adguard_device_saved)
    AdGuardDeviceNotice.UsedOnPhone -> stringResource(R.string.adguard_device_used_on_phone, deviceName)
    AdGuardDeviceNotice.OthersAllowed -> stringResource(R.string.adguard_device_others_allowed)
    AdGuardDeviceNotice.OthersDenied -> stringResource(R.string.adguard_doh_others_denied)
    AdGuardDeviceNotice.NewPassword -> stringResource(R.string.adguard_doh_new_done)
    AdGuardDeviceNotice.SelectedNotApplied -> stringResource(R.string.adguard_device_selected_not_applied)
    AdGuardDeviceNotice.NotConfirmed -> stringResource(R.string.adguard_home_change_unsure)
    is AdGuardDeviceNotice.Failed -> errorText(notice.error)
}

@Composable
private fun errorText(error: AdGuardDeviceActionError): String = stringResource(
    when (error) {
        AdGuardDeviceActionError.Offline -> R.string.network_error_please_try_again
        AdGuardDeviceActionError.NotAllowed -> R.string.adguard_device_error_not_allowed
        AdGuardDeviceActionError.Gone -> R.string.adguard_device_error_gone
        AdGuardDeviceActionError.NameRefused -> R.string.adguard_add_device_name_refused
        AdGuardDeviceActionError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
        AdGuardDeviceActionError.PermissionNeeded -> R.string.adguard_device_error_permission
        AdGuardDeviceActionError.PrivateDnsFailed -> R.string.adguard_device_error_private_dns
        AdGuardDeviceActionError.Unknown -> R.string.unknown_error
    },
)

// --- Previews (not seen on a phone; plan Task 4c) ---

private val previewDetail = AdGuardDeviceDetail(
    AdGuardDevice(
        "d1", "Pixel 9", AdGuardDeviceType.Android, "s1", true, PrivateDnsHostname.parse("d1.d.adguard-dns.com"),
        dohPassword = false, dohPasswordOnly = false,
    ),
    AdGuardDeviceAddresses(
        dnsOverTls = "tls://d1.d.adguard-dns.com",
        dnsOverHttps = "https://d.adguard-dns.com/dns-query/d1",
        dnsOverQuic = "quic://d1.d.adguard-dns.com",
    ),
)

private val previewState = AdGuardDeviceUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
    deviceId = "d1",
    detail = previewDetail,
    dedicated = AdGuardDedicatedAddresses(emptyList(), listOf("2001:db8:c000::d1", "2001:db8:c000::1:d1")),
    lastActivityMillis = System.currentTimeMillis() - 3_600_000L,
    activityKnown = true,
    counts = AdGuardCounts(2_412, 17),
    protocol = "DOT",
    servers = listOf(
        AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true),
        AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true),
    ),
)

@Composable
private fun PreviewContent(state: AdGuardDeviceUiState, canControlPrivateDns: Boolean = true, privateDnsOn: Boolean? = true) {
    AdnsTheme {
        AdGuardDeviceContent(state, canControlPrivateDns, privateDnsOn, actions = AdGuardDeviceActions())
    }
}

@Preview(name = "AdGuard device · other · light", showBackground = true, heightDp = 1600)
@Preview(name = "AdGuard device · other · dark", showBackground = true, heightDp = 1600, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceOtherPreview() = PreviewContent(previewState)

@Preview(name = "AdGuard device · this phone · light", showBackground = true)
@Preview(name = "AdGuard device · this phone · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceThisPhonePreview() = PreviewContent(
    previewState.copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")),
)

@Preview(name = "AdGuard device · this phone, not switched on · light", showBackground = true)
@Preview(name = "AdGuard device · this phone, not switched on · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceNotOnPreview() = PreviewContent(
    previewState.copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")), privateDnsOn = false,
)

private const val PREVIEW_LOGIN = "d1:example"

private val previewPassword = previewState.copy(
    detail = previewDetail.copy(
        device = previewDetail.device.copy(dohPassword = true, dohPasswordOnly = false),
        dohWithPassword = AdGuardSecretAddress("https://$PREVIEW_LOGIN@d.adguard-dns.com/dns-query"),
    ),
)

@Preview(name = "AdGuard device · DoH password · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard device · DoH password · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDevicePasswordPreview() = PreviewContent(previewPassword)

@Preview(name = "AdGuard device · DoH password, this phone", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardDevicePasswordThisPhonePreview() = PreviewContent(
    previewPassword.copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")),
)

@Preview(name = "AdGuard device · DoH password not known", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardDevicePasswordUnknownPreview() = PreviewContent(
    previewState.copy(detail = previewDetail.copy(device = previewDetail.device.copy(dohPassword = null, dohPasswordOnly = null))),
)

@Preview(name = "AdGuard device · new DoH password? · light", showBackground = true)
@Preview(name = "AdGuard device · new DoH password? · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceNewPasswordPreview() = PreviewContent(previewPassword.copy(dohQuestion = AdGuardDohQuestion.NewPassword))

@Preview(name = "AdGuard device · deny other protocols? · light", showBackground = true)
@Preview(name = "AdGuard device · deny other protocols? · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardDeviceDenyPreview() = PreviewContent(previewPassword.copy(dohQuestion = AdGuardDohQuestion.DenyOthers))

private val previewClosed = previewPassword.copy(
    detail = previewPassword.detail?.let { it.copy(device = it.device.copy(dohPasswordOnly = true)) },
)

@Preview(name = "AdGuard device · this phone, only DoH with a password · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard device · this phone, only DoH with a password · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceClosedThisPhonePreview() = PreviewContent(
    previewClosed.copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")),
)

@Preview(name = "AdGuard device · only DoH with a password · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardDeviceClosedPreview() = PreviewContent(previewClosed)

@Preview(name = "AdGuard device · server off · light", showBackground = true)
@Preview(name = "AdGuard device · server off · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceServerOffPreview() = PreviewContent(
    previewState.copy(servers = previewState.servers.map { it.copy(protectionEnabled = false) }),
)

@Preview(name = "AdGuard device · no permission · light", showBackground = true)
@Preview(name = "AdGuard device · no permission · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceNoPermissionPreview() = PreviewContent(
    previewState.copy(lastActivityMillis = null, counts = AdGuardCounts(0, 0), protocol = null, silent = true), canControlPrivateDns = false,
)

@Preview(name = "AdGuard device · rename · light", showBackground = true)
@Preview(name = "AdGuard device · rename · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceRenamePreview() = PreviewContent(
    previewState.copy(edit = AdGuardDeviceEdit.Name("", error = AdGuardNameError.Required)),
)

private val previewLinkState = previewState.copy(
    detail = previewDetail.copy(
        device = previewDetail.device.copy(name = "Living Room TV", type = AdGuardDeviceType.SmartTv, privateDnsHost = PrivateDnsHostname.parse("stv-s1-tv.d.adguard-dns.com")),
    ),
)

@Preview(name = "AdGuard device · added by a link · light", showBackground = true, heightDp = 900)
@Preview(name = "AdGuard device · added by a link · dark", showBackground = true, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceByLinkPreview() = PreviewContent(previewLinkState)

@Preview(name = "AdGuard device · move may cut off · light", showBackground = true)
@Preview(name = "AdGuard device · move may cut off · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceMovePreview() = PreviewContent(previewState.copy(edit = AdGuardDeviceEdit.Server("s2", mayCutOff = true)))

@Preview(name = "AdGuard device · remove · light", showBackground = true)
@Preview(name = "AdGuard device · remove · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceRemovePreview() = PreviewContent(
    previewState.copy(
        confirmingRemove = true,
        phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com"),
    ),
)

@Preview(name = "AdGuard device · offline · light", showBackground = true)
@Preview(name = "AdGuard device · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDeviceOfflinePreview() = PreviewContent(
    AdGuardDeviceUiState(account = previewState.account, deviceId = "d1", error = AdGuardLoadError.Offline),
)
