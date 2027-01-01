package org.rafee_m.dnshub.ui.screens
import android.provider.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.TextButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.rafee_m.dnshub.R
import androidx.compose.ui.res.stringResource


import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.ui.components.DnsSwitch
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.TabSnackbarHost
import org.rafee_m.dnshub.ui.components.dialogs.InformationDialog
import org.rafee_m.dnshub.ui.components.refresh.AdnsPullToRefresh
import org.rafee_m.dnshub.ui.screens.settings.AccountChoices
import org.rafee_m.dnshub.ui.screens.settings.AccountSwitcher
import org.rafee_m.dnshub.ui.screens.settings.accountName
import org.rafee_m.dnshub.ui.screens.settings.rememberScrollVisibilityConnection
import org.rafee_m.dnshub.ui.screens.settings.serviceName
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The Home tab: the phone's Private DNS with ADNS's big switch and, for an account that has something to show, a part of its
 * own below it.
 *
 * Without [belowSwitch] everything stands in the middle of the screen, as in ADNS. What doesn't fit (a large font, a phone held
 * sideways) scrolls: a `Column` with a fixed height simply cut it off, the switch included.
 *
 * @param showPhone `false` in dashboard-only mode: the app doesn't manage the phone's Private DNS there, so only the account's part is left.
 * @param blocksNothing the account behind the switch certainly blocks nothing right now, although Private DNS is on.
 * @param vpnOn a VPN is on, which may use DNS servers of its own: said for every provider, because Android goes on calling Private DNS "on".
 * @param scrollState kept by the caller, so the page is where it was after a look at another tab.
 * @param onRefresh pull to refresh; `null` where there is nothing to read again.
 * @param belowSwitch the account's part, as items of this list.
 * @param snackbarHostState its messages; `null` where there are none.
 * @param accounts for an account without a part of its own below the switch: a row with its name and the list of the others.
 */
@Composable
fun HomeScreen(
    isEnabled: Boolean,
    runningTime: StateFlow<String>,
    onToggle: () -> Unit,
    controlsEnabled: Boolean = true,
    server: String,
    onEditClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    innerPadding: PaddingValues,
    showPhone: Boolean = true,
    blocksNothing: Boolean = false,
    vpnOn: Boolean = false,
    scrollState: LazyListState = rememberLazyListState(),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    belowSwitch: (LazyListScope.() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    accounts: AccountChoices = AccountChoices.None,
) {
    val scrollConnection = rememberScrollVisibilityConnection(scrollState, onScrollVisibilityChange)
    val list: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            // As high as the screen between the clock and the tab bar; `heightIn(min)` lets it grow when the content is higher.
            val screenHeight = maxHeight - statusBar - innerPadding.calculateTopPadding() - innerPadding.calculateBottomPadding()
            LazyColumn(
                state = scrollState,
                contentPadding = innerPadding,
                // Alone, the phone's part mostly fits: then a drag must not hide the tab bar, or the middle would jump.
                modifier = Modifier
                    .fillMaxSize()
                    // Outside the list, as on the other tabs: nothing scrolls under the clock.
                    .padding(top = statusBar)
                    .padding(horizontal = 16.dp)
                    .then(if (belowSwitch == null) Modifier else Modifier.nestedScroll(scrollConnection)),
            ) {
                if (!showPhone) {
                    // As on the other tabs.
                    item(key = "title") {
                        Text(
                            text = stringResource(R.string.home),
                            style = MaterialTheme.typography.pageTitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 82.dp, bottom = 24.dp),
                        )
                    }
                } else item(key = "phone") {
                    PhonePart(
                        isEnabled = isEnabled,
                        headline = homeHeadline(isEnabled, blocksNothing),
                        runningTime = runningTime,
                        onToggle = onToggle,
                        controlsEnabled = controlsEnabled,
                        vpnOn = vpnOn && isEnabled,
                        server = server,
                        onEditClick = onEditClick,
                        onSettingsClick = onSettingsClick,
                        accounts = accounts.takeIf { belowSwitch == null } ?: AccountChoices.None,
                        modifier = if (belowSwitch == null) {
                            // The space below makes up for the clock above: the middle stays the middle of the screen.
                            Modifier.heightIn(min = screenHeight).padding(bottom = statusBar)
                        } else {
                            // Where the titles of the other tabs start.
                            Modifier.padding(top = 82.dp, bottom = 16.dp)
                        },
                    )
                }
                belowSwitch?.invoke(this)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (onRefresh == null) {
            list()
        } else {
            AdnsPullToRefresh(refreshing = refreshing, onRefresh = onRefresh) { list() }
        }
        snackbarHostState?.let { TabSnackbarHost(it, innerPadding, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** The big line. It must not say goodbye to ads while AdGuard is known to let them all through (H2). */
@StringRes
internal fun homeHeadline(privateDnsOn: Boolean, blocksNothing: Boolean): Int = when {
    !privateDnsOn -> R.string.blockerndisabled
    blocksNothing -> R.string.adguard_protection_disabled
    else -> R.string.goooodbyenads
}

/** What Home says and does about this phone, for every account. */
@Composable
private fun PhonePart(
    isEnabled: Boolean,
    @StringRes headline: Int,
    runningTime: StateFlow<String>,
    onToggle: () -> Unit,
    controlsEnabled: Boolean,
    vpnOn: Boolean,
    server: String,
    onEditClick: () -> Unit,
    onSettingsClick: () -> Unit,
    accounts: AccountChoices,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(headline),
            style = MaterialTheme.typography.pageTitle,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 48.sp,
            lineHeight = 48.sp,
        )

        Spacer(modifier = Modifier.height(32.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(text = stringResource(R.string.private_dns))
                    Text(
                        text = if (isEnabled) stringResource(R.string.running) else stringResource(R.string.not_running),
                        color = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                IconButton(
                    modifier = Modifier.align(Alignment.Top),
                    onClick = onSettingsClick,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.settings),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // A device's hostname is long: it wraps instead of squeezing the button.
                Column(Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.server))
                    Text(text = server)
                }
                IconButton(
                    modifier = Modifier.align(Alignment.Top),
                    onClick = onEditClick,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.change_provider),
                    )
                }
            }

            accounts.active?.takeIf { accounts.offered }?.let { AccountRow(it, accounts) }

            Column(
                modifier = Modifier.alpha(if (isEnabled) 1f else 0f)
            ) {
                Text(text = stringResource(R.string.uptime))
                UptimeText(runningTime)
            }
        }

        if (vpnOn) VpnNotice(Modifier.padding(top = 24.dp))
        Spacer(modifier = Modifier.height(if (vpnOn) 32.dp else 48.dp))

        DnsSwitch(
            // Sideways or on a tablet it would otherwise cover the whole screen.
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 400.dp),
            isEnabled = isEnabled,
            onToggle = onToggle,
            enabled = controlsEnabled,
        )
    }
}

/**
 * A VPN that uses its own DNS servers goes past everything set up here, without a sign of it anywhere else. Above the switch, where it is seen without
 * scrolling.
 */
@Composable
private fun VpnNotice(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    ExpressiveCard(modifier, containerColor = colors.tertiaryContainer) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.onTertiaryContainer)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_vpn_title), style = MaterialTheme.typography.titleMedium, color = colors.onTertiaryContainer)
                Text(stringResource(R.string.home_vpn_body), style = MaterialTheme.typography.bodyMedium, color = colors.onTertiaryContainer)
            }
        }
        TextButton(
            onClick = {
                try {
                    context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                } catch (_: android.content.ActivityNotFoundException) {
                    // A phone without this settings page: the text has said what matters.
                }
            },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(stringResource(R.string.home_vpn_settings), color = colors.onTertiaryContainer)
        }
    }
}

/** Which account the app shows, built like the rows above it: what it is, its value, and a button that changes it. */
@Composable
private fun AccountRow(account: Account, accounts: AccountChoices) = AccountSwitcher(accounts) { open ->
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = stringResource(serviceName(account.service)))
            Text(text = accountName(account))
        }
        IconButton(onClick = { open?.invoke() }) {
            Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(R.string.change_account))
        }
    }
}

/**
 * The uptime, which changes every second. It is collected here and nowhere higher: **recomposition** (Compose running
 * a composable again because a state it read changed) then redraws just this text. Collected in `MainActivity`, as it
 * was until 2026-12-23, each second ran the whole app's UI again, on every tab. Off the Home tab nobody collects,
 * so the flow's `WhileSubscribed` also stops its once-a-second loop. Nor in the background: `collectAsState` would go on there, for a composition lives
 * as long as its activity, on screen or not.
 * https://developer.android.com/develop/ui/compose/performance/bestpractices#defer-reads
 */
@Composable
private fun UptimeText(runningTime: StateFlow<String>) {
    val text by runningTime.collectAsStateWithLifecycle()
    Text(text = text)
}

@Composable
fun UpdateDialog(
    version: String,
    onClose: () -> Unit = {},
) {
    val context = LocalContext.current
    InformationDialog(
        title = stringResource(R.string.new_update),
        body = stringResource(
            R.string.version_v_is_available_would_you_like_to_download_it,
            version,
        ),
        confirmLabel = stringResource(R.string.download),
        onConfirm = {
            val url = org.rafee_m.dnshub.viewmodel.RELEASES_PAGE_URL
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            try {
                context.startActivity(intent)
            } catch (e: android.content.ActivityNotFoundException) {
                Log.e("MainActivity", "No browser found to open release URL", e)
            }
            onClose()
        },
        onDismiss = onClose,
    )
}


@Preview(showBackground = true)
@Composable
fun UpdateDialogPreview() {
    AdnsTheme {
        UpdateDialog(
            version = "1.0.0",
            onClose = {}
        )
    }
}

@Preview(name = "Home · light", showBackground = true)
@Preview(name = "Home · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Home · large font", showBackground = true, fontScale = 2f)
@Composable
private fun HomeScreenPreview() = AdnsTheme {
    Surface {
        HomeScreen(
            isEnabled = true,
            runningTime = MutableStateFlow("00:05:23"),
            onToggle = {},
            server = "dns.example",
            innerPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Home · VPN · light", showBackground = true)
@Preview(name = "Home · VPN · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Home · VPN · large font", showBackground = true, fontScale = 2f)
@Composable
private fun HomeVpnPreview() = AdnsTheme {
    Surface {
        HomeScreen(
            isEnabled = true,
            runningTime = MutableStateFlow("00:05:23"),
            onToggle = {},
            server = "dns.example",
            innerPadding = PaddingValues(0.dp),
            vpnOn = true,
        )
    }
}
