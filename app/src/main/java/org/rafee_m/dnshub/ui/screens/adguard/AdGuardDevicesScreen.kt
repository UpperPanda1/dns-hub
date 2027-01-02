package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAddDeviceError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAddDeviceForm
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDevicesUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDevicesViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPhoneSetting

/**
 * Settings → Devices: the devices of the AdGuard server being configured, and "Add device" (screens design §7.11;
 * plan 2026-12-13, Task 3). Laid out like the Servers page ([AdGuardServersContent]). A row opens its device
 * ([AdGuardDeviceScreen], Task 4c).
 */
@Composable
fun AdGuardDevicesScreen(
    onBack: () -> Unit,
    onSignInAgain: (AccountId) -> Unit,
    onOpenDevice: (deviceId: String, addedName: String?) -> Unit,
    onOpenLinks: () -> Unit,
) {
    val viewModel: AdGuardDevicesViewModel = viewModel(factory = AdGuardDevicesViewModel.Factory)
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.open() }

    // After "Add device", the new device's page opens (the website's "connect" step): "Use on this phone" is right
    // there, and that page says "<name> added".
    val added = state.added
    LaunchedEffect(added) {
        if (added == null) return@LaunchedEffect
        viewModel.consumeAdded()
        onOpenDevice(added.id, added.name)
    }

    AdGuardDevicesContent(
        state = state,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onBack = onBack,
        onStartAdding = viewModel::startAdding,
        onAddNameChange = viewModel::setAddName,
        onAddTypeChange = viewModel::setAddType,
        onConfirmAdd = viewModel::confirmAdd,
        onDismissAdd = viewModel::dismissAdd,
        onOpenDevice = { onOpenDevice(it, null) },
        onSpan = viewModel::setSpan,
        onOpenLinks = onOpenLinks,
    )
}

@Composable
fun AdGuardDevicesContent(
    state: AdGuardDevicesUiState,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onBack: () -> Unit,
    onStartAdding: () -> Unit,
    onAddNameChange: (String) -> Unit,
    onAddTypeChange: (AdGuardDeviceType) -> Unit,
    onConfirmAdd: () -> Unit,
    onDismissAdd: () -> Unit,
    onOpenDevice: (String) -> Unit = {},
    onSpan: (AdGuardStatsSpan) -> Unit = {},
    onOpenLinks: () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
) {
    val serverName = state.account?.profileName ?: state.serverId
    // Only once the list is known (before that "Add" could go to a server AdGuard just refused), and not after AdGuard
    // ended the sign-in: then the page offers "Sign in" instead.
    val canAdd = state.loaded && state.serverId != null && state.error != AdGuardLoadError.SignedOut
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_devices_title),
        description = serverName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
        floatingActionButton = {
            if (canAdd) {
                ExtendedFloatingActionButton(
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.adguard_add_device)) },
                    onClick = onStartAdding,
                )
            }
        },
    ) {
        loadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (state.phoneUsesUnknownDevice) {
            item { Notice(stringResource(R.string.adguard_device_unknown_on_phone), Icons.Filled.Info) }
        }
        if (state.loaded && state.devices.isEmpty()) {
            item { Notice(stringResource(R.string.adguard_devices_empty), Icons.Filled.DevicesOther) }
        }
        val rows = state.rows
        if (rows.isNotEmpty()) {
            item(key = "period") {
                // As on Servers: the same menu in the same place.
                Column(Modifier.padding(bottom = 8.dp)) {
                    AdGuardSpanMenu(state.span, onSpan)
                    // Its place is always there, so the rows don't jump.
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp)) {
                        if (state.outdated) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        itemsIndexed(rows, key = { _, row -> row.device.id }) { index, row ->
            Column(Modifier.padding(bottom = 4.dp)) {
                ResourceSettingRow(
                    title = row.device.name,
                    description = deviceDescription(row),
                    supporting = row.counts?.let { counts ->
                        {
                            Text(
                                text = blockedOfRequests(counts),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alpha(if (state.outdated) 0.5f else 1f),
                            )
                        }
                    },
                    // "This phone" is also written in the description, so the mark isn't colour alone.
                    highlighted = row.isThisPhone,
                    leading = { Icon(row.device.type.icon(), contentDescription = null) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    position = segmentPosition(index, rows.size),
                    alignment = Alignment.CenterVertically,
                    onClick = { onOpenDevice(row.device.id) },
                )
            }
        }
        state.usage?.takeIf { state.loaded && it.limit > 0 }?.let { usage ->
            item { AdGuardUsageLine(R.string.adguard_devices_usage, usage) }
        }
        if (canAdd) {
            item(key = "links") {
                Column(Modifier.padding(top = 16.dp)) {
                    NavigationSettingRow(
                        title = stringResource(R.string.adguard_devices_link),
                        description = stringResource(R.string.adguard_devices_link_description),
                        leading = { Icon(Icons.Filled.Link, contentDescription = null) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onOpenLinks,
                    )
                }
            }
        }
        // Room under the last row for the add button, as on the other list pages (GenericListScreen).
        if (canAdd) item { Spacer(Modifier.height(80.dp)) }
    }

    state.addForm?.let { form ->
        AddDeviceDialog(
            form = form,
            serverName = serverName.orEmpty(),
            onNameChange = onAddNameChange,
            onTypeChange = onAddTypeChange,
            onConfirm = onConfirmAdd,
            onDismiss = onDismissAdd,
        )
    }
}

/**
 * "Add device": a name (this phone's model to start with) and a type. The device goes to the server this page shows;
 * another server is chosen in Settings → Server (a deviation from §7.11's picker, plan Task 3).
 */
@Composable
private fun AddDeviceDialog(
    form: AdGuardAddDeviceForm,
    serverName: String,
    onNameChange: (String) -> Unit,
    onTypeChange: (AdGuardDeviceType) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    FormDialog(
        title = stringResource(R.string.adguard_add_device),
        confirmLabel = stringResource(R.string.add),
        body = stringResource(R.string.adguard_add_device_body, serverName),
        submitting = form.submitting,
        errorMessage = form.error?.let { addErrorText(it) },
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    ) {
        // The dialog's own content doesn't scroll; nine types and the keyboard need it on small phones.
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = form.name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.adguard_device_name)) },
                isError = form.nameError != null,
                enabled = !form.submitting,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    form.nameError?.let { error ->
                        Text(
                            when (error) {
                                AdGuardNameError.Required -> stringResource(R.string.adguard_device_name_required)
                                AdGuardNameError.TooLong -> stringResource(R.string.adguard_device_name_too_long)
                            },
                        )
                    }
                },
            )
            Text(
                text = stringResource(R.string.adguard_device_type),
                style = MaterialTheme.typography.settingsLabel,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
            )
            AdGuardRadioRows(
                options = AdGuardDeviceType.entries.map { AdGuardChoice(it, typeLabel(it)) },
                selected = form.type,
                enabled = !form.submitting,
                onSelect = onTypeChange,
            )
        }
    }
}

/** The first load's spinner, and the error card (with "Sign in" when AdGuard refused the account); as on Servers. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.loadStateItems(
    state: AdGuardDevicesUiState,
    onRetry: () -> Unit,
    onSignInAgain: () -> Unit,
) {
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
                        onAction = onSignInAgain,
                        actionLabel = stringResource(R.string.sign_in),
                    )
                    AdGuardLoadError.Offline -> LoadingError(
                        message = stringResource(R.string.network_error_please_try_again),
                        onAction = onRetry,
                    )
                    AdGuardLoadError.Unknown -> LoadingError(
                        message = stringResource(R.string.unknown_error),
                        onAction = onRetry,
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
private fun deviceDescription(row: AdGuardDeviceRow): String {
    val device = row.device
    return listOfNotNull(
        typeLabel(device.type),
        stringResource(R.string.adguard_device_this_phone).takeIf { row.isThisPhone },
        stringResource(R.string.adguard_device_by_link).takeIf { device.addedByLink },
        stringResource(R.string.adguard_device_protection_off).takeIf { device.protectionEnabled == false },
        stringResource(R.string.adguard_device_doh_only).takeIf { device.dohPasswordOnly == true },
        // The website's "Last activity" column, as one more part of the line ("2 hours ago").
        row.lastActivityMillis?.let { relativeTime(it) },
        // And its "Connection protocol"; a device that asks without encryption is seen here at a glance.
        securedProtocol(row.protocol) ?: stringResource(R.string.adguard_logs_plain).takeIf { isPlainProtocol(row.protocol) },
    ).joinToString(" · ")
}

@Composable
internal fun typeLabel(type: AdGuardDeviceType): String = stringResource(
    when (type) {
        AdGuardDeviceType.Android -> R.string.adguard_device_type_android
        AdGuardDeviceType.Ios -> R.string.adguard_device_type_ios
        AdGuardDeviceType.Windows -> R.string.adguard_device_type_windows
        AdGuardDeviceType.Mac -> R.string.adguard_device_type_mac
        AdGuardDeviceType.Linux -> R.string.adguard_device_type_linux
        AdGuardDeviceType.Router -> R.string.adguard_device_type_router
        AdGuardDeviceType.SmartTv -> R.string.adguard_device_type_smart_tv
        AdGuardDeviceType.GameConsole -> R.string.adguard_device_type_game_console
        AdGuardDeviceType.Other -> R.string.adguard_device_type_other
    },
)

internal fun AdGuardDeviceType.icon(): ImageVector = when (this) {
    AdGuardDeviceType.Android -> Icons.Filled.PhoneAndroid
    AdGuardDeviceType.Ios -> Icons.Filled.PhoneIphone
    AdGuardDeviceType.Windows -> Icons.Filled.DesktopWindows
    AdGuardDeviceType.Mac -> Icons.Filled.LaptopMac
    AdGuardDeviceType.Linux -> Icons.Filled.Computer
    AdGuardDeviceType.Router -> Icons.Filled.Router
    AdGuardDeviceType.SmartTv -> Icons.Filled.Tv
    AdGuardDeviceType.GameConsole -> Icons.Filled.SportsEsports
    AdGuardDeviceType.Other -> Icons.Filled.DevicesOther
}

@Composable
private fun addErrorText(error: AdGuardAddDeviceError): String = stringResource(
    when (error) {
        AdGuardAddDeviceError.LimitReached -> R.string.adguard_add_device_limit_reached
        AdGuardAddDeviceError.NotInPlan -> R.string.adguard_add_device_not_in_plan
        AdGuardAddDeviceError.NameRefused -> R.string.adguard_add_device_name_refused
        AdGuardAddDeviceError.NotAllowed -> R.string.adguard_add_device_not_allowed
        AdGuardAddDeviceError.ServerGone -> R.string.adguard_add_device_server_gone
        AdGuardAddDeviceError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
        AdGuardAddDeviceError.Offline -> R.string.network_error_please_try_again
        AdGuardAddDeviceError.Unknown -> R.string.unknown_error
    },
)

// --- Previews (not seen on a phone; plan Task 3) ---

private val previewAccount =
    Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true)

private val previewDevices = listOf(
    AdGuardDevice("d1", "Living room TV", AdGuardDeviceType.SmartTv, "s1", true, null),
    AdGuardDevice("d2", "Pixel 9", AdGuardDeviceType.Android, "s1", true, PrivateDnsHostname.parse("d2.d.adguard-dns.com")),
    AdGuardDevice("d3", "Work laptop", AdGuardDeviceType.Windows, "s1", false, null),
)

private val previewState = AdGuardDevicesUiState(
    account = previewAccount,
    devices = previewDevices,
    counts = mapOf("d1" to AdGuardCounts(120, 31), "d2" to AdGuardCounts(2_412, 17)),
    activity = mapOf("d1" to System.currentTimeMillis() - 7_200_000L, "d2" to System.currentTimeMillis() - 60_000L),
    protocols = mapOf("d1" to "DNS", "d2" to "DOT"),
    loaded = true,
    usage = AdGuardUsage(3, 5),
    phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d2.d.adguard-dns.com"),
)

@Composable
private fun PreviewContent(state: AdGuardDevicesUiState) {
    AdnsTheme {
        AdGuardDevicesContent(
            state = state,
            onRefresh = {}, onSignInAgain = {}, onBack = {}, onStartAdding = {},
            onAddNameChange = {}, onAddTypeChange = {}, onConfirmAdd = {}, onDismissAdd = {},
        )
    }
}

@Preview(name = "AdGuard devices · light", showBackground = true)
@Preview(name = "AdGuard devices · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDevicesPreview() = PreviewContent(previewState)

@Preview(name = "AdGuard devices empty · light", showBackground = true)
@Preview(name = "AdGuard devices empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDevicesEmptyPreview() =
    PreviewContent(previewState.copy(devices = emptyList(), usage = AdGuardUsage(0, 5)))

@Preview(name = "AdGuard add device · light", showBackground = true)
@Preview(name = "AdGuard add device · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAddDevicePreview() = PreviewContent(
    previewState.copy(
        addForm = AdGuardAddDeviceForm(name = "Pixel 9", error = AdGuardAddDeviceError.LimitReached),
    ),
)

@Preview(name = "AdGuard devices offline · light", showBackground = true)
@Preview(name = "AdGuard devices offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDevicesOfflinePreview() = PreviewContent(
    AdGuardDevicesUiState(account = previewAccount, error = AdGuardLoadError.Offline),
)
