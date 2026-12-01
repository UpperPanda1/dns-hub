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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardPlan
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInMode

/** AdGuard's dashboard: plan, billing and API keys stay there (screens design §7.14, §8). Opened in the browser. */
private const val ADGUARD_DASHBOARD_URL = "https://adguard-dns.io/en/dashboard/"

/**
 * Settings → AdGuard DNS settings (screens design §7.14): who is signed in, the plan, how much of each limit is used,
 * a link to the website, and Logout. The ViewModel is shared with the Servers page and loads once per account.
 */
@Composable
fun AdGuardAccountScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardAccountViewModel = viewModel(factory = AdGuardAccountViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(viewModel) { viewModel.open() }
    LaunchedEffect(state.signedOut) {
        if (state.signedOut) {
            viewModel.consumeSignedOut()
            onBack()
        }
    }
    AdGuardAccountContent(
        state = state,
        onRefresh = viewModel::refresh,
        onOpenWebsite = { uriHandler.openUri(ADGUARD_DASHBOARD_URL) },
        onSignOut = viewModel::signOut,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdGuardAccountContent(
    state: AdGuardAccountUiState,
    onRefresh: () -> Unit,
    onOpenWebsite: () -> Unit,
    onSignOut: () -> Unit,
    onSignInAgain: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmSignOut by remember { mutableStateOf(false) }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_account_title),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
    ) {
        loadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        val account = state.account ?: return@SettingsScreenScaffold
        item {
            Group(stringResource(R.string.adguard_account_section)) {
                ResourceSettingRow(
                    title = account.email ?: stringResource(R.string.api_key_account),
                    description = state.method?.let { signInMethodText(it) },
                    position = if (state.overview != null) SegmentPosition.First else SegmentPosition.Single,
                )
                state.overview?.let { overview ->
                    ResourceSettingRow(
                        title = planName(overview.plan),
                        description = planStatus(overview.plan),
                        position = SegmentPosition.Last,
                    )
                }
            }
        }
        state.overview?.let { overview ->
            item {
                Group(stringResource(R.string.adguard_usage_section)) {
                    ExpressiveCard {
                        UsageRows(overview)
                    }
                }
            }
        }
        item {
            Group(stringResource(R.string.adguard_more_section)) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_manage_on_website),
                    description = stringResource(R.string.adguard_manage_on_website_description),
                    position = SegmentPosition.First,
                    trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = onOpenWebsite,
                )
                ActionSettingRow(
                    title = stringResource(R.string.logout),
                    position = SegmentPosition.Last,
                    onClick = { confirmSignOut = true },
                )
            }
        }
    }
    if (confirmSignOut) {
        DestructiveConfirmationDialog(
            title = stringResource(R.string.logout_confirmation_title),
            body = stringResource(
                if (state.method == AdGuardSignInMode.ApiKey) {
                    R.string.adguard_logout_message_api_key
                } else {
                    R.string.adguard_logout_message_password
                },
            ),
            confirmLabel = stringResource(R.string.logout),
            onConfirm = {
                confirmSignOut = false
                onSignOut()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

/**
 * Settings → Server (screens design §7.4): which server Settings, Stats and Logs show. Choosing one never changes
 * the phone's Private DNS (S2).
 */
@Composable
fun AdGuardServersScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardAccountViewModel = viewModel(factory = AdGuardAccountViewModel.Factory)
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.open() }
    AdGuardServersContent(
        state = state,
        onSelect = viewModel::selectServer,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onBack = onBack,
    )
}

@Composable
fun AdGuardServersContent(
    state: AdGuardAccountUiState,
    onSelect: (AdGuardServer) -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_servers_title),
        description = stringResource(R.string.adguard_server_description),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
    ) {
        loadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        itemsIndexed(state.servers, key = { _, server -> server.id }) { index, server ->
            val selected = server.id == state.account?.profileId
            Column(Modifier.padding(bottom = 4.dp)) {
                ResourceSettingRow(
                    title = server.name,
                    description = serverDescription(server),
                    selected = selected,
                    onClick = { onSelect(server) },
                    leading = { RadioButton(selected = selected, onClick = null) },
                    position = segmentPosition(index, state.servers.size),
                    alignment = Alignment.CenterVertically,
                )
            }
        }
    }
}

/** The first load's spinner, and the error card (with "Sign in" when AdGuard refused the account). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.loadStateItems(
    state: AdGuardAccountUiState,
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

/** A group label above its rows, written like the NextDNS settings pages' group labels. */
@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.settingsLabel,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        content()
    }
}

@Composable
private fun UsageRows(overview: AdGuardAccountOverview) {
    val rows = listOf(
        R.string.adguard_usage_requests to overview.requests,
        R.string.adguard_usage_devices to overview.devices,
        R.string.adguard_usage_servers to overview.servers,
        R.string.adguard_usage_user_rules to overview.userRules,
        R.string.adguard_usage_access_rules to overview.accessRules,
        R.string.adguard_usage_dedicated_ipv4 to overview.dedicatedIpv4,
    ).mapNotNull { (label, usage) -> usage?.let { label to it } }
    rows.forEachIndexed { index, (label, usage) ->
        if (index > 0) Spacer(Modifier.height(16.dp))
        UsageRow(stringResource(label), usage)
    }
}

/**
 * "Devices · 2 of 5" with a wavy bar (D12: usage bars). A limit of 0 means the plan doesn't include it: no bar, just
 * the words. The row reads as one sentence for TalkBack (`semantics(mergeDescendants)`), so the bar isn't announced
 * separately.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UsageRow(label: String, usage: AdGuardUsage) {
    val number = remember { NumberFormat.getIntegerInstance() }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                text = if (usage.limit == 0L) {
                    stringResource(R.string.adguard_usage_not_in_plan)
                } else {
                    stringResource(R.string.adguard_usage_value, number.format(usage.used), number.format(usage.limit))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (usage.limit > 0L) {
            Spacer(Modifier.height(8.dp))
            val fraction = (usage.used.toFloat() / usage.limit.toFloat()).coerceIn(0f, 1f)
            LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun signInMethodText(method: AdGuardSignInMode): String = stringResource(
    when (method) {
        AdGuardSignInMode.Password -> R.string.adguard_sign_in_method_password
        AdGuardSignInMode.ApiKey -> R.string.adguard_sign_in_method_api_key
    },
)

/** AdGuard's plan constants in words; a constant we don't know reads as "Plan unknown", never the raw value. */
@Composable
private fun planName(plan: AdGuardPlan): String = stringResource(
    when (plan.type) {
        "STARTER" -> R.string.adguard_plan_starter
        "PERSONAL" -> R.string.adguard_plan_personal
        "TEAM" -> R.string.adguard_plan_team
        "ENTERPRISE" -> R.string.adguard_plan_enterprise
        else -> R.string.adguard_plan_unknown
    },
)

@Composable
private fun planStatus(plan: AdGuardPlan): String? = when (plan.status) {
    "VALID" -> stringResource(R.string.adguard_plan_status_valid)
    "EXPIRED" -> stringResource(R.string.adguard_plan_status_expired)
    "BLOCKED" -> stringResource(R.string.adguard_plan_status_blocked)
    else -> null
}

private val previewAccount =
    Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true)
private val previewOverview = AdGuardAccountOverview(
    plan = AdGuardPlan("STARTER", "VALID"),
    requests = AdGuardUsage(829, 300_000),
    devices = AdGuardUsage(2, 5),
    servers = AdGuardUsage(1, 2),
    userRules = AdGuardUsage(12, 100),
    accessRules = AdGuardUsage(0, 100),
    dedicatedIpv4 = AdGuardUsage(0, 0),
)
private val previewServerList = listOf(
    AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true),
    AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 1, protectionEnabled = true),
)

@Preview(name = "AdGuard account · light", showBackground = true)
@Preview(name = "AdGuard account · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccountContentPreview() {
    AdnsTheme {
        AdGuardAccountContent(
            state = AdGuardAccountUiState(
                account = previewAccount,
                method = AdGuardSignInMode.Password,
                overview = previewOverview,
            ),
            onRefresh = {}, onOpenWebsite = {}, onSignOut = {}, onSignInAgain = {}, onBack = {},
        )
    }
}

@Preview(name = "AdGuard account · offline · light", showBackground = true)
@Preview(name = "AdGuard account · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccountOfflinePreview() {
    AdnsTheme {
        AdGuardAccountContent(
            state = AdGuardAccountUiState(
                account = previewAccount,
                method = AdGuardSignInMode.ApiKey,
                error = AdGuardLoadError.Offline,
            ),
            onRefresh = {}, onOpenWebsite = {}, onSignOut = {}, onSignInAgain = {}, onBack = {},
        )
    }
}

@Preview(name = "AdGuard servers · light", showBackground = true)
@Preview(name = "AdGuard servers · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardServersContentPreview() {
    AdnsTheme {
        AdGuardServersContent(
            state = AdGuardAccountUiState(account = previewAccount, servers = previewServerList),
            onSelect = {}, onRefresh = {}, onSignInAgain = {}, onBack = {},
        )
    }
}
