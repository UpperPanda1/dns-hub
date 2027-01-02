package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardPlan
import org.rafee_m.dnshub.data.adguard.account.AdGuardTimezone
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountSettingsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogExportViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInMode

/** AdGuard's dashboard: plan, billing and API keys stay there (screens design §7.14, §8). Opened in the browser. */
internal const val ADGUARD_DASHBOARD_URL = "https://adguard-dns.io/en/dashboard/"

/** The login itself, which AdGuard's other products share. Where the website's "AdGuard account settings" leads (live 2027-01-02). */
private const val ADGUARD_ACCOUNT_URL = "https://adguardaccount.com/account/"

/**
 * Settings → AdGuard DNS settings (screens design §7.14): who is signed in, the plan, how much of each limit is used,
 * what AdGuard keeps of the requests, the log as a file, a link to the website, and Logout. Shown again, the page reads quietly what may have changed.
 */
@Composable
fun AdGuardAccountScreen(onBack: () -> Unit, onTimezone: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardAccountViewModel = viewModel(factory = AdGuardAccountViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val settingsViewModel = adGuardAccountSettingsViewModel()
    val settings by settingsViewModel.state.collectAsState()
    var retention by rememberSaveable { mutableStateOf<AdGuardKept?>(null) }
    val uriHandler = LocalUriHandler.current
    val clear = adGuardClearViewModel("account")
    val export: AdGuardLogExportViewModel = viewModel(factory = AdGuardLogExportViewModel.factory)
    val exports by export.state.collectAsState()
    // Another account: the open dialog was about the log of the one before.
    var askExport by rememberSaveable(state.account?.id?.value) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, settingsViewModel) {
        viewModel.open()
        settingsViewModel.open()
    }
    LaunchedEffect(state.signedOut) {
        if (state.signedOut) {
            viewModel.consumeSignedOut()
            onBack()
        }
    }
    AdGuardAccountContent(
        state = state,
        settings = settings,
        settingsActions = AdGuardAccountSettingsActions(
            onChange = settingsViewModel::set,
            onRetention = { retention = it },
            onTimezone = onTimezone,
            onRetry = settingsViewModel::refresh,
            onOpenWebsite = { uriHandler.openUri(ADGUARD_DASHBOARD_URL + "account") },
        ),
        onRefresh = {
            viewModel.refresh()
            settingsViewModel.refresh()
        },
        onOpenWebsite = { uriHandler.openUri(ADGUARD_DASHBOARD_URL) },
        onOpenAdGuardAccount = { uriHandler.openUri(ADGUARD_ACCOUNT_URL) },
        exporting = state.account?.let { exports.isRunning(it.id) } == true,
        onExport = { askExport = true },
        onClear = { clear.ask(it, AdGuardClearScope.Account) },
        onActionOnWebsite = { uriHandler.openUri(ADGUARD_DASHBOARD_URL + "account") },
        onSignOut = viewModel::signOut,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onBack = onBack,
        snackbarHostState = snackbar,
    )
    // Another account, or nobody knows what is kept: the list was about something else.
    LaunchedEffect(settings.settings == null) { if (settings.settings == null) retention = null }
    retention?.takeIf { settings.settings != null }?.let { kept ->
        val log = kept == AdGuardKept.Log
        AdGuardRetentionDialog(
            kept = kept,
            stored = if (log) settings.logRetention else settings.statisticsRetention,
            busy = settings.saving != null,
            onSave = {
                retention = null
                settingsViewModel.set(if (log) AdGuardAccountChange.LogRetention(it) else AdGuardAccountChange.StatisticsRetention(it))
            },
            onDismiss = { retention = null },
        )
    }
    AdGuardAccountSettingsHost(settings, settingsViewModel, snackbar)
    state.account?.let { AdGuardLogExportHost(it.id, askExport, onAsked = { askExport = false }, settings, exports, export, snackbar) }
    // Nothing here changes with it: the plan's number of requests stays (measured 2026-12-29).
    AdGuardClearHost(clear, snackbar)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdGuardAccountContent(
    state: AdGuardAccountUiState,
    settings: AdGuardAccountSettingsUiState,
    settingsActions: AdGuardAccountSettingsActions,
    onRefresh: () -> Unit,
    onOpenWebsite: () -> Unit,
    onOpenAdGuardAccount: () -> Unit,
    exporting: Boolean,
    onExport: () -> Unit,
    onClear: (AdGuardClearWhat) -> Unit,
    onActionOnWebsite: () -> Unit,
    onSignOut: () -> Unit,
    onSignInAgain: () -> Unit,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    var confirmSignOut by remember { mutableStateOf(false) }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_account_title),
        refreshing = state.refreshing || settings.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        loadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        val account = state.account ?: return@SettingsScreenScaffold
        item {
            AdGuardGroup(stringResource(R.string.adguard_account_section)) {
                ResourceSettingRow(
                    title = account.email ?: stringResource(R.string.api_key_account),
                    description = state.method?.let { signInMethodText(it) },
                    position = if (state.overview != null) SegmentPosition.First else SegmentPosition.Single,
                )
                state.overview?.let { overview ->
                    ResourceSettingRow(
                        title = planName(overview.plan),
                        description = planStatus(overview.plan),
                        position = if (settings.settings != null) SegmentPosition.Middle else SegmentPosition.Last,
                    )
                    // Nothing to choose here, so no arrow: only Team and Enterprise plans can have it raised.
                    settings.settings?.let { ResourceSettingRow(title = stringResource(R.string.adguard_rate_limit), description = rateLimitText(it), position = SegmentPosition.Last) }
                }
            }
        }
        state.overview?.let { overview ->
            item {
                AdGuardGroup(stringResource(R.string.adguard_usage_section)) {
                    ExpressiveCard {
                        UsageRows(overview, state.averageRequests)
                    }
                }
            }
        }
        adGuardAccountSettingsItem(settings, settingsActions)
        item {
            AdGuardGroup(stringResource(R.string.adguard_device_actions_title)) {
                // Before what deletes it.
                if (account.hasAdGuardWebApi) {
                    AdGuardLogExportRow(exporting, SegmentPosition.First, onClick = onExport)
                } else {
                    AdGuardLogExportOnWebsiteRow(SegmentPosition.First, onClick = onActionOnWebsite)
                }
                AdGuardClearRow(AdGuardClearWhat.Logs, SegmentPosition.Middle, enabled = true, onClick = { onClear(AdGuardClearWhat.Logs) })
                if (account.hasAdGuardWebApi) {
                    AdGuardClearRow(AdGuardClearWhat.Statistics, SegmentPosition.Last, enabled = true, onClick = { onClear(AdGuardClearWhat.Statistics) })
                } else {
                    AdGuardClearOnWebsiteRow(stringResource(R.string.adguard_clear_stats), SegmentPosition.Last, onClick = onActionOnWebsite)
                }
            }
        }
        item {
            AdGuardGroup(stringResource(R.string.adguard_more_section)) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_manage_on_website),
                    description = stringResource(R.string.adguard_manage_on_website_description),
                    position = SegmentPosition.First,
                    trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = onOpenWebsite,
                )
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_login_settings),
                    description = stringResource(R.string.adguard_login_settings_description),
                    position = SegmentPosition.Middle,
                    trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = onOpenAdGuardAccount,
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

@Composable
private fun UsageRows(overview: AdGuardAccountOverview, averageRequests: Long?) {
    val average = averageRequests?.let {
        pluralStringResource(R.plurals.adguard_usage_average, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), NumberFormat.getIntegerInstance().format(it))
    }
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
        AdGuardUsageRow(stringResource(label), usage, note = average.takeIf { label == R.string.adguard_usage_requests })
    }
}

/**
 * "Devices · 2 of 5" with a wavy bar (D12: usage bars). A limit of 0 means the plan doesn't include it: no bar, just
 * the words. The row reads as one sentence for TalkBack (`semantics(mergeDescendants)`), so the bar isn't announced
 * separately.
 *
 * @param note a line below the bar; [alarming] gives it the colour of an error.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdGuardUsageRow(label: String, usage: AdGuardUsage, note: String? = null, alarming: Boolean = false) {
    val number = remember { NumberFormat.getIntegerInstance() }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        // With a large font the number goes below the label instead of breaking it in the middle of the word.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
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
        note?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (alarming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

/** How many requests AdGuard answers at a time. It doesn't say what its default is. */
@Composable
private fun rateLimitText(settings: AdGuardAccountSettings): String = settings.requestsPerSecond?.let {
    pluralStringResource(R.plurals.adguard_rate_limit_raised, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), NumberFormat.getIntegerInstance().format(it))
} ?: stringResource(R.string.adguard_rate_limit_default)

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
private val previewSettings = AdGuardAccountSettingsUiState(
    account = previewAccount.copy(hasAdGuardWebApi = true),
    settings = AdGuardAccountSettings(
        protected = true,
        keeping = AdGuardKeeping(logging = true, log = AdGuardRetention.Days90, statistics = AdGuardRetention.Days30),
        timezone = AdGuardTimezone("Europe/Berlin", "(UTC+01:00) Europe/Berlin"),
        reports = false,
    ),
)
private val noSettingsActions = AdGuardAccountSettingsActions({}, {}, {}, {}, {})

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
                averageRequests = 1_537L,
            ),
            settings = previewSettings,
            settingsActions = noSettingsActions,
            onRefresh = {}, onOpenWebsite = {}, onOpenAdGuardAccount = {}, exporting = false, onExport = {}, onClear = {}, onActionOnWebsite = {}, onSignOut = {}, onSignInAgain = {}, onBack = {},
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
            settings = AdGuardAccountSettingsUiState(account = previewAccount),
            settingsActions = noSettingsActions,
            onRefresh = {}, onOpenWebsite = {}, onOpenAdGuardAccount = {}, exporting = false, onExport = {}, onClear = {}, onActionOnWebsite = {}, onSignOut = {}, onSignInAgain = {}, onBack = {},
        )
    }
}
