package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServersNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServersUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServersViewModel

/** What the Servers page can do; one object instead of many lambda parameters (state hoisting, CLAUDE.md §9). */
class AdGuardServersActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
    val onSpan: (AdGuardStatsSpan) -> Unit = {},
    val onSelect: (AdGuardServer) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onRename: (AdGuardServer) -> Unit = {},
    val onDelete: (AdGuardServer) -> Unit = {},
    val dialog: AdGuardServerDialogActions = AdGuardServerDialogActions(),
)

/**
 * Settings → Server (screens design §7.4; plan 2026-12-25-adguard-servers, Task 4): the website's Servers page, and the server's name
 * and "Delete server" from its settings page. A tap on a row makes it the server Settings, Stats and Logs are about; that never
 * changes the phone's Private DNS (S2).
 */
@Composable
fun AdGuardServersScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardServersViewModel = viewModel(factory = AdGuardServersViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel) { viewModel.open() }

    val notice = state.notice
    val text = notice?.let { noticeText(it) }
    val action = if (notice is AdGuardServersNotice.Created) stringResource(R.string.adguard_servers_configure) else null
    LaunchedEffect(notice) {
        if (text == null) return@LaunchedEffect
        // Long: it may say that another server is configured from now on. As on Home, only consumed once it was really over.
        when (snackbar.showSnackbar(text, action, duration = SnackbarDuration.Long)) {
            SnackbarResult.ActionPerformed -> viewModel.configureCreated()
            SnackbarResult.Dismissed -> viewModel.consumeNotice()
        }
    }

    AdGuardServersContent(
        state = state,
        snackbarHostState = snackbar,
        actions = AdGuardServersActions(
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onSignInAgain = { state.account?.id?.let(onSignInAgain) },
            onSpan = viewModel::setSpan,
            onSelect = viewModel::select,
            onCreate = viewModel::startCreating,
            onRename = viewModel::startRenaming,
            onDelete = viewModel::askDelete,
            dialog = AdGuardServerDialogActions(
                onName = viewModel::setName,
                onConfirmName = viewModel::confirmName,
                onMoveTo = viewModel::setMoveTo,
                onRetry = viewModel::retryDelete,
                onConfirmDelete = viewModel::confirmDelete,
                onOpenWebsite = {
                    viewModel.dismiss()
                    uriHandler.openUri(ADGUARD_DASHBOARD_URL)
                },
                onDismiss = viewModel::dismiss,
            ),
        ),
    )
}

@Composable
fun AdGuardServersContent(
    state: AdGuardServersUiState,
    actions: AdGuardServersActions,
    snackbarHostState: SnackbarHostState? = null,
) {
    val rows = state.rows
    // Only once the list is known, and not after AdGuard ended the sign-in: then the page offers "Sign in".
    val canCreate = rows.isNotEmpty() && state.error != AdGuardLoadError.SignedOut
    SettingsScreenScaffold(
        onBack = actions.onBack,
        title = stringResource(R.string.adguard_servers_title),
        description = stringResource(R.string.adguard_server_description),
        refreshing = state.refreshing,
        onRefresh = actions.onRefresh,
        snackbarHostState = snackbarHostState,
        floatingActionButton = {
            if (canCreate) {
                ExtendedFloatingActionButton(
                    // Material leaves the text out of what TalkBack reads, so the icon has to say it.
                    icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.adguard_servers_create)) },
                    text = { Text(stringResource(R.string.adguard_servers_create)) },
                    onClick = actions.onCreate,
                )
            }
        },
    ) {
        adGuardLoadStateItems(state.loading, state.error, actions.onRefresh, actions.onSignInAgain)
        if (rows.isNotEmpty()) {
            item(key = "period") {
                Column(Modifier.padding(bottom = 8.dp)) {
                    AdGuardSpanMenu(state.span, actions.onSpan)
                    // Its place is always there, so the rows don't jump.
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp)) {
                        if (state.outdated) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        itemsIndexed(rows, key = { _, row -> row.server.id }) { index, row ->
            Column(Modifier.padding(bottom = 4.dp)) {
                ServerRow(row, state.outdated, segmentPosition(index, rows.size), actions)
            }
        }
        state.usage?.takeIf { rows.isNotEmpty() && it.limit > 0 }?.let { usage ->
            // Counted from the list: AdGuard's own counter may be from before the last change.
            item(key = "usage") { AdGuardUsageLine(R.string.adguard_servers_usage, usage.copy(used = rows.size.toLong())) }
        }
        // Room under the last row for the button, as on Devices.
        if (canCreate) item { Spacer(Modifier.height(80.dp)) }
    }
    state.dialog?.let { AdGuardServersDialogs(it, actions.dialog) }
}

@Composable
private fun ServerRow(row: AdGuardServerRow, outdated: Boolean, position: SegmentPosition, actions: AdGuardServersActions) {
    val number = remember { NumberFormat.getIntegerInstance() }
    ResourceSettingRow(
        title = row.server.name,
        description = serverDescription(row.server),
        supporting = row.counts?.let { counts ->
            {
                Text(
                    text = stringResource(R.string.adguard_home_server_blocked, number.format(counts.blocked), number.format(counts.requests)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alpha(if (outdated) 0.5f else 1f),
                )
            }
        },
        selected = row.chosen,
        leading = { RadioButton(selected = row.chosen, onClick = null) },
        trailing = { ServerMenu(row, actions) },
        position = position,
        alignment = Alignment.CenterVertically,
        onClick = { actions.onSelect(row.server) },
    )
}

@Composable
private fun ServerMenu(row: AdGuardServerRow, actions: AdGuardServersActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            // Every row has this button: read aloud, each names its server.
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.adguard_servers_actions, row.server.name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.adguard_servers_rename)) },
                onClick = {
                    open = false
                    actions.onRename(row.server)
                },
            )
            if (row.canDelete) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.adguard_servers_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        open = false
                        actions.onDelete(row.server)
                    },
                )
            }
        }
    }
}

@Composable
private fun noticeText(notice: AdGuardServersNotice): String = when (notice) {
    is AdGuardServersNotice.Created -> stringResource(R.string.adguard_servers_created, notice.server.name)
    AdGuardServersNotice.Saved -> stringResource(R.string.adguard_device_saved)
    is AdGuardServersNotice.Deleted -> listOfNotNull(
        stringResource(R.string.adguard_servers_deleted, notice.name),
        notice.nowConfigured?.let { stringResource(R.string.adguard_servers_now_configured, it) },
    ).joinToString(". ")
    is AdGuardServersNotice.ChosenGone -> stringResource(R.string.adguard_servers_chosen_gone, notice.nowConfigured)
    AdGuardServersNotice.Unsure -> stringResource(R.string.adguard_home_change_unsure)
}

// --- Previews (not seen on a phone) ---

internal val previewServersState = AdGuardServersUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s2", "Kids", signedIn = true, hasAdGuardWebApi = true),
    servers = listOf(
        AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true),
        AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 1, protectionEnabled = true),
        AdGuardServer("s3", "A guest room with a rather long name for one line", isDefault = false, devicesCount = 0, protectionEnabled = true),
    ),
    devices = listOf(
        AdGuardDevice("d1", "Pixel 9", AdGuardDeviceType.Android, "s1", true, privateDnsHost = null),
        AdGuardDevice("d2", "Tablet", AdGuardDeviceType.Android, "s2", true, privateDnsHost = null),
    ),
    counts = mapOf("d1" to AdGuardCounts(2_412, 17), "d2" to AdGuardCounts(120, 31)),
    usage = AdGuardUsage(3, 5),
)

@Composable
private fun PreviewServers(state: AdGuardServersUiState) = AdnsTheme { AdGuardServersContent(state, AdGuardServersActions()) }

@Preview(name = "AdGuard servers · light", showBackground = true)
@Preview(name = "AdGuard servers · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard servers · large font", showBackground = true, heightDp = 1400, fontScale = 2f)
@Composable
private fun AdGuardServersPreview() = PreviewServers(previewServersState)

@Preview(name = "AdGuard servers · another period loads", showBackground = true)
@Composable
private fun AdGuardServersOutdatedPreview() = PreviewServers(previewServersState.copy(outdated = true, span = AdGuardStatsSpan.Days7))

@Preview(name = "AdGuard servers · one server, no numbers", showBackground = true)
@Composable
private fun AdGuardServersOnePreview() =
    PreviewServers(previewServersState.copy(servers = previewServersState.servers.take(1), counts = null, usage = AdGuardUsage(1, 1)))

@Preview(name = "AdGuard servers · offline · light", showBackground = true)
@Preview(name = "AdGuard servers · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardServersOfflinePreview() =
    PreviewServers(AdGuardServersUiState(account = previewServersState.account, error = AdGuardLoadError.Offline))
