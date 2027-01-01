package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.ui.screens.settings.AccountChoices
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsViewModel

/**
 * What Home needs to know about the active AdGuard account.
 *
 * @param blocksNothing AdGuard certainly lets everything through although the phone's Private DNS is on.
 * @param items the account's part, below the switch.
 * @param snackbar where [overlay]'s messages appear.
 * @param overlay the question and the messages about protection; call it once beside Home.
 */
internal class AdGuardHomePart(
    val blocksNothing: Boolean,
    val refreshing: Boolean,
    val onRefresh: () -> Unit,
    val items: LazyListScope.() -> Unit,
    val snackbar: SnackbarHostState,
    val overlay: @Composable () -> Unit,
)

/**
 * The AdGuard part of Home while Home is on screen; `null` when the active account isn't a signed-in AdGuard one.
 *
 * @param privateDnsOn Android uses the phone's Private DNS setting right now; `null` in dashboard-only mode.
 * @param vpnOn a VPN is on: nothing is called "protected" then.
 * @param takeChanged whether the user was in Settings since the last call; asking resets it.
 * @param onOpenStats [onOpenLogs] show that tab; what it shows is set already.
 * @param onOpenDevices shows Settings → Devices, or with an id that device's page.
 * @param onOpenAccount shows Settings → the account page; Back leads here again.
 * @param onOpenServer shows Settings for the server that has just become the configured one.
 * @param accounts what the arrow beside "AdGuard DNS" offers.
 */
@Composable
internal fun rememberAdGuardHomePart(
    privateDnsOn: Boolean?,
    vpnOn: Boolean,
    takeChanged: () -> Boolean,
    onSignInAgain: (AccountId) -> Unit,
    onOpenStats: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenDevices: (hasServer: Boolean, deviceId: String?) -> Unit,
    accounts: AccountChoices = AccountChoices.None,
): AdGuardHomePart? {
    val viewModel: AdGuardHomeViewModel = viewModel(key = "adguard-home", factory = AdGuardHomeViewModel.Factory)
    // The other tabs' own ViewModels: same keys, same owner (the activity).
    val stats: AdGuardStatsViewModel = viewModel(key = ADGUARD_STATS_KEY, factory = AdGuardStatsViewModel.Factory)
    val logs: AdGuardLogsViewModel = viewModel(key = ADGUARD_LOGS_KEY, factory = AdGuardLogsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    val snackbar = remember { SnackbarHostState() }
    val changed by rememberUpdatedState(takeChanged)

    // When Home appears, and each time the app comes back to it: it may have been in the background for hours. The effect ends
    // when Home is left. https://developer.android.com/topic/libraries/architecture/lifecycle#repeatonlifecycle
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle, state.account?.id) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.open(changed = changed()) }
    }

    if (state.account == null) return null
    val actions = remember(viewModel, stats, logs, onSignInAgain, onOpenStats, onOpenLogs, onOpenServer, onOpenAccount, onOpenDevices) {
        AdGuardHomeActions(
            onSpan = viewModel::setSpan,
            onRefresh = viewModel::refresh,
            onSignInAgain = { viewModel.state.value.account?.id?.let(onSignInAgain) },
            onOpenStats = { server ->
                stats.show(viewModel.state.value.span, viewModel.serversOf(server))
                onOpenStats()
            },
            onOpenBlocked = { server ->
                viewModel.logFilter(blocked = true, server = server)?.let { filter ->
                    logs.show(filter)
                    onOpenLogs()
                }
            },
            onConfigure = { server ->
                viewModel.configure(server)
                onOpenServer()
            },
            onOpenDevices = { deviceId -> onOpenDevices(viewModel.state.value.hasTabs, deviceId) },
            onProtection = viewModel::setProtection,
            onOpenAccount = onOpenAccount,
        )
    }
    return AdGuardHomePart(
        blocksNothing = state.phoneStatus(privateDnsOn)?.blocksNothing == true,
        refreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        items = { adGuardHomeBlock(state, privateDnsOn, actions, accounts, vpnOn) },
        snackbar = snackbar,
        overlay = {
            AdGuardHomeOverlay(
                state = state,
                viewModel = viewModel,
                snackbar = snackbar,
                onOpenWebsite = {
                    viewModel.websiteOpened()
                    uriHandler.openUri(ADGUARD_DASHBOARD_URL)
                },
            )
        },
    )
}
