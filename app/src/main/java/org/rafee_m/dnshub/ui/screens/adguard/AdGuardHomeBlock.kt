package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardPlan
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.adGuardPrivateDnsHostname
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneStatus
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionChange
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.changePercent
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.screens.HomeScreen
import org.rafee_m.dnshub.ui.screens.settings.AccountChoices
import org.rafee_m.dnshub.ui.screens.settings.AccountSwitcher
import org.rafee_m.dnshub.ui.screens.settings.AccountSwitcherTitle
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeServer
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardHomeUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPhoneSetting

// Home's part of an AdGuard account, below the phone's switch (screens design §7.3; plan 2026-12-24-adguard-home, Task 4). What
// the website's Home shows, put together from the pieces of the Stats tab and the account page.

/** What the part's buttons do. A server of `null` means the whole account. */
internal class AdGuardHomeActions(
    val onSpan: (AdGuardStatsSpan) -> Unit,
    val onRefresh: () -> Unit,
    val onSignInAgain: () -> Unit,
    val onOpenStats: (AdGuardServer?) -> Unit,
    val onOpenBlocked: (AdGuardServer?) -> Unit,
    val onConfigure: (AdGuardServer) -> Unit,
    /** The Devices page, or with an id that device's own. */
    val onOpenDevices: (deviceId: String?) -> Unit,
    val onProtection: (AdGuardProtectionTarget, on: Boolean) -> Unit,
    /** The account page, where what AdGuard keeps is set. */
    val onOpenAccount: () -> Unit,
)

/**
 * The part as items of Home's list.
 *
 * @param privateDnsOn Android uses the phone's Private DNS setting right now; `null` where the app doesn't manage it (dashboard-only
 *   mode): then nothing is said about the phone itself.
 * @param accounts what the arrow beside "AdGuard DNS" offers.
 */
internal fun LazyListScope.adGuardHomeBlock(
    state: AdGuardHomeUiState,
    privateDnsOn: Boolean?,
    actions: AdGuardHomeActions,
    accounts: AccountChoices = AccountChoices.None,
) {
    val account = state.account ?: return
    // About the phone, so right under its switch: there it is seen without scrolling, above the tab bar.
    if (!state.loading) state.phoneStatus(privateDnsOn)?.let { status -> item(key = "status") { StatusCard(status, state, actions) } }
    item(key = "account") { AccountHeader(account, accounts) }
    adGuardLoadStateItems(state.loading, state.error, onRetry = actions.onRefresh, onSignInAgain = actions.onSignInAgain)
    if (state.loading) return

    // Not after a first read that failed completely: then there is only the error.
    if (state.servers != null || state.accountSwitch != null) {
        item(key = "protection") {
            Box(Modifier.padding(bottom = 16.dp)) {
                AccountProtection(state) { on -> actions.onProtection(AdGuardProtectionTarget.Account, on) }
            }
        }
    }
    state.overview?.let { overview -> item(key = "usage") { UsageCard(overview, state.month) } }
    // Also when only the numbers failed: another period may work. With nothing at all there is only the error.
    if (state.totals != null || state.servers != null) item(key = "period") { PeriodBar(state, actions) }
    state.counting?.let { why -> item(key = "counting") { AdGuardCountingNotice(why, actions.onOpenAccount) } }
    state.totals?.let { totals -> item(key = "totals") { Totals(totals, state, actions) } }
    val servers = state.serverRows
    if (servers.isNotEmpty()) {
        item(key = "servers") {
            Box(Modifier.padding(top = 8.dp)) { AdGuardGroupLabel(stringResource(R.string.adguard_home_servers)) }
        }
        items(servers, key = { "server ${it.server.id}" }, contentType = { "server" }) { row -> ServerCard(row, state, actions) }
    }
}

/** Whose numbers these are: above it Home speaks about the phone, below about the account, and the phone may use another one. */
@Composable
private fun AccountHeader(account: Account, accounts: AccountChoices) {
    AccountSwitcher(accounts, Modifier.padding(bottom = 16.dp)) { open ->
        AccountSwitcherTitle(
            text = stringResource(R.string.adguard_dns_service_name),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            open = open,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = account.email ?: stringResource(R.string.api_key_account),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Whether AdGuard protects this phone, in words and with an icon, and the button that puts it right. */
@Composable
private fun StatusCard(status: AdGuardPhoneStatus, state: AdGuardHomeUiState, actions: AdGuardHomeActions) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        status.blocksNothing -> colors.errorContainer to colors.onErrorContainer
        status == AdGuardPhoneStatus.Protected -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceContainer to colors.onSurface
    }
    val icon = when (status) {
        AdGuardPhoneStatus.Protected -> Icons.Filled.CheckCircle
        AdGuardPhoneStatus.Connected, AdGuardPhoneStatus.OtherProvider, AdGuardPhoneStatus.PrivateDnsOff -> Icons.Filled.Info
        AdGuardPhoneStatus.UnknownDevice, AdGuardPhoneStatus.DohPasswordOnly, AdGuardPhoneStatus.RequestsUsedUp, AdGuardPhoneStatus.AccountOff,
        AdGuardPhoneStatus.DeviceOff, AdGuardPhoneStatus.ServerOff, AdGuardPhoneStatus.NothingOn,
        -> Icons.Filled.Warning
    }
    fun enable(target: AdGuardProtectionTarget): Pair<Int, () -> Unit> =
        R.string.adguard_home_enable_protection to { actions.onProtection(target, true) }
    val action: Pair<Int, () -> Unit>? = when (status) {
        AdGuardPhoneStatus.OtherProvider, AdGuardPhoneStatus.UnknownDevice -> R.string.adguard_devices_title to { actions.onOpenDevices(null) }
        // On the device's page it is one tap, with an explanation beside it.
        AdGuardPhoneStatus.DohPasswordOnly -> state.phoneDevice?.let { device -> R.string.adguard_home_open_device to { actions.onOpenDevices(device.id) } }
        AdGuardPhoneStatus.AccountOff -> enable(AdGuardProtectionTarget.Account)
        AdGuardPhoneStatus.DeviceOff -> state.phoneDevice?.let { enable(AdGuardProtectionTarget.Device(it.id)) }
        AdGuardPhoneStatus.ServerOff -> state.phoneServer?.let { enable(AdGuardProtectionTarget.Server(it.id)) }
        // Which page to switch on is the user's choice: Settings shows them all for this server.
        AdGuardPhoneStatus.NothingOn -> state.phoneServer?.let { server -> R.string.settings to { actions.onConfigure(server) } }
        // Nothing in the app brings requests back.
        AdGuardPhoneStatus.RequestsUsedUp, AdGuardPhoneStatus.Protected, AdGuardPhoneStatus.Connected, AdGuardPhoneStatus.PrivateDnsOff -> null
    }
    ExpressiveCard(Modifier.padding(bottom = 16.dp), containerColor = container) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = content)
            Text(statusText(status, state), style = MaterialTheme.typography.bodyLarge, color = content, modifier = Modifier.weight(1f))
        }
        action?.let { (label, onClick) ->
            TextButton(onClick = onClick, enabled = state.saving == null, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(label), color = if (status.blocksNothing) content else colors.primary)
            }
        }
    }
}

@Composable
private fun statusText(status: AdGuardPhoneStatus, state: AdGuardHomeUiState): String {
    val device = state.phoneDevice?.name.orEmpty()
    val server = state.phoneServer?.name
    return when (status) {
        AdGuardPhoneStatus.OtherProvider ->
            stringResource(if (state.devices?.isEmpty() == true) R.string.adguard_home_no_devices else R.string.adguard_home_other_provider)
        AdGuardPhoneStatus.PrivateDnsOff -> stringResource(R.string.adguard_home_private_dns_off)
        AdGuardPhoneStatus.UnknownDevice -> stringResource(R.string.adguard_home_unknown_device)
        AdGuardPhoneStatus.DohPasswordOnly -> stringResource(R.string.adguard_home_doh_only, device)
        AdGuardPhoneStatus.RequestsUsedUp -> stringResource(R.string.adguard_home_requests_used_up, state.month?.startsAgain?.let { dayText(it) }.orEmpty())
        AdGuardPhoneStatus.AccountOff -> stringResource(R.string.adguard_home_account_off)
        AdGuardPhoneStatus.DeviceOff -> stringResource(R.string.adguard_home_device_off)
        AdGuardPhoneStatus.ServerOff -> stringResource(R.string.adguard_home_server_off, server.orEmpty())
        AdGuardPhoneStatus.NothingOn -> stringResource(R.string.adguard_home_nothing_on, server.orEmpty())
        AdGuardPhoneStatus.Protected -> stringResource(R.string.adguard_home_protected, device, server.orEmpty())
        AdGuardPhoneStatus.Connected -> server?.let { stringResource(R.string.adguard_home_connected, device, it) }
            ?: stringResource(R.string.adguard_home_connected_no_server, device)
    }
}

/** The three limits the website's Home shows; the others are on the account page. */
@Composable
private fun UsageCard(overview: AdGuardAccountOverview, month: AdGuardMonth?) {
    val rows = listOf(
        R.string.adguard_usage_devices to overview.devices,
        R.string.adguard_usage_servers to overview.servers,
    ).mapNotNull { (label, usage) -> usage?.let { label to it } }
    val requests = overview.requests
    if (requests == null && rows.isEmpty()) return
    Column(Modifier.padding(bottom = 16.dp)) {
        AdGuardGroupLabel(stringResource(R.string.adguard_usage_section))
        ExpressiveCard {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                requests?.let {
                    AdGuardUsageRow(
                        label = stringResource(R.string.adguard_usage_requests),
                        usage = it,
                        // A plan without a limit has nothing that starts again.
                        note = month?.takeIf { _ -> it.limit > 0 }?.let { shown -> monthText(shown) },
                        alarming = month != null && month.limit != AdGuardRequestLimit.Fine,
                    )
                }
                rows.forEach { (label, usage) -> AdGuardUsageRow(stringResource(label), usage) }
            }
        }
    }
}

@Composable
private fun monthText(month: AdGuardMonth): String = stringResource(
    when (month.limit) {
        AdGuardRequestLimit.Fine -> R.string.adguard_usage_month
        AdGuardRequestLimit.NearlyUsedUp -> R.string.adguard_usage_month_nearly
        AdGuardRequestLimit.UsedUp -> R.string.adguard_usage_month_used_up
    },
    dayText(month.startsAgain),
)

/** "February 1, 2027", as the phone's language writes it. */
@Composable
private fun dayText(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(day, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(day) }
}

@Composable
private fun PeriodBar(state: AdGuardHomeUiState, actions: AdGuardHomeActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        AdGuardSpanMenu(state.span, actions.onSpan, spans = state.spans)
        // Its place is always there, so the cards don't jump.
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            if (state.outdated) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Totals(totals: AdGuardHomeTotals, state: AdGuardHomeUiState, actions: AdGuardHomeActions) {
    if (totals.stats.requests == 0L) {
        // Zeros of the period before say nothing about the one being read.
        if (!state.outdated && state.counting == null) {
            val longest = state.spans.last()
            AdGuardNoticeCard(
                text = stringResource(R.string.adguard_stats_empty),
                icon = Icons.Filled.Info,
                actionLabel = stringResource(longest.label()).takeIf { state.span != longest },
                onAction = { actions.onSpan(longest) },
            )
        }
        return
    }
    val onPick: (AdGuardStatsPick) -> Unit = { pick ->
        if (pick == AdGuardStatsPick.Blocked) actions.onOpenBlocked(null) else actions.onOpenStats(null)
    }
    Box(Modifier.padding(bottom = 16.dp).alpha(if (state.outdated) 0.5f else 1f)) {
        AdGuardStatsTotalCard(
            stats = totals.stats,
            onPick = onPick.takeIf { state.hasTabs && !state.outdated },
            details = changeLines(totals).takeIf { it.isNotEmpty() }?.let { lines -> { ChangeLines(lines) } },
        )
    }
}

/** The website's "+ 7 %" in words: a bare number beside the requests would be read as their change, but it is the blocked ones'. */
@Composable
private fun changeLines(totals: AdGuardHomeTotals): List<String> {
    val number = remember { NumberFormat.getIntegerInstance() }
    val blocked = changePercent(totals.blockedBefore, totals.stats.blocked)?.let { change ->
        stringResource(if (change > 0) R.string.adguard_home_blocked_more else R.string.adguard_home_blocked_less, abs(change))
    }
    val companies = totals.companies?.takeIf { it > 0 }?.let { count ->
        val change = changePercent(totals.companiesBefore, count)?.let { change ->
            stringResource(if (change > 0) R.string.adguard_home_companies_more else R.string.adguard_home_companies_fewer, abs(change))
        }
        // Android's plural rules take an Int; which form is right doesn't change beyond it.
        val quantity = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        listOfNotNull(pluralStringResource(R.plurals.adguard_home_companies, quantity, number.format(count)), change).joinToString(" · ")
    }
    return listOfNotNull(blocked, companies)
}

@Composable
private fun ChangeLines(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { line ->
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
        }
    }
}

/** One server: its numbers in the period, and the ways to its requests and settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerCard(row: AdGuardHomeServer, state: AdGuardHomeUiState, actions: AdGuardHomeActions) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val server = row.server
    ExpressiveCard(Modifier.padding(bottom = 8.dp)) {
        Text(server.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = listOfNotNull(
                row.counts?.let { stringResource(R.string.adguard_home_server_blocked, number.format(it.blocked), number.format(it.requests)) },
                pluralStringResource(R.plurals.adguard_devices_count, server.devicesCount, server.devicesCount),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(if (state.outdated) 0.5f else 1f),
        )
        ServerProtection(row, enabled = state.saving == null) { on -> actions.onProtection(AdGuardProtectionTarget.Server(server.id), on) }
        FlowRow(modifier = Modifier.align(Alignment.End).padding(top = 4.dp)) {
            if (state.hasTabs) {
                ServerButton(
                    label = stringResource(R.string.adguard_logs_blocked),
                    server = server.name,
                    // Nothing blocked: the log would only be empty.
                    enabled = !state.outdated && (row.counts?.blocked ?: 0) > 0,
                    onClick = { actions.onOpenBlocked(server) },
                )
                ServerButton(stringResource(R.string.stats), server.name, enabled = !state.outdated) { actions.onOpenStats(server) }
            }
            ServerButton(stringResource(R.string.settings), server.name) { actions.onConfigure(server) }
        }
    }
}

/** Every server has the same buttons: read aloud, each names its server. */
@Composable
private fun ServerButton(label: String, server: String, enabled: Boolean = true, onClick: () -> Unit) {
    val spoken = stringResource(R.string.adguard_home_server_action, label, server)
    TextButton(onClick = onClick, enabled = enabled) { Text(label, Modifier.semantics { contentDescription = spoken }) }
}

// --- Previews (not seen on a phone) ---

private val previewServers = listOf(
    AdGuardServer("s1", "Main", isDefault = true, devicesCount = 1, protectionEnabled = true),
    AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = false),
)

internal val previewHomeState = AdGuardHomeUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Main", signedIn = true, hasAdGuardWebApi = true),
    totals = AdGuardHomeTotals(previewStats, companies = 26, blockedBefore = 33, companiesBefore = 30),
    overview = AdGuardAccountOverview(
        plan = AdGuardPlan("STARTER", "VALID"),
        requests = AdGuardUsage(14_527, 300_000),
        devices = AdGuardUsage(2, 5),
        servers = AdGuardUsage(2, 2),
        userRules = null,
        accessRules = null,
        dedicatedIpv4 = null,
    ),
    servers = previewServers,
    devices = listOf(
        AdGuardDevice(
            "d1", "Pixel 9", AdGuardDeviceType.Android, "s1", protectionEnabled = true,
            privateDnsHost = adGuardPrivateDnsHostname("tls://d1e2f3a4.d.adguard-dns.com"),
            dohPasswordOnly = false,
        ),
    ),
    counts = mapOf("d1" to AdGuardCounts(932, 36)),
    accountOn = true,
    month = AdGuardMonth(AdGuardRequestLimit.Fine, LocalDate.of(2027, 2, 1)),
    phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1e2f3a4.d.adguard-dns.com"),
)

@Composable
internal fun PreviewHome(state: AdGuardHomeUiState, privateDnsOn: Boolean? = true) = AdnsTheme {
    Surface {
        HomeScreen(
            isEnabled = privateDnsOn == true,
            runningTime = MutableStateFlow("00:05:23"),
            onToggle = {},
            server = "d1e2f3a4.d.adguard-dns.com",
            innerPadding = PaddingValues(0.dp),
            showPhone = privateDnsOn != null,
            blocksNothing = state.phoneStatus(privateDnsOn)?.blocksNothing == true,
            belowSwitch = { adGuardHomeBlock(state, privateDnsOn, AdGuardHomeActions({}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {})) },
        )
    }
}

@Preview(name = "AdGuard Home · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard Home · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard Home · large font", showBackground = true, heightDp = 2800, fontScale = 2f)
@Composable
private fun AdGuardHomePreview() = PreviewHome(previewHomeState)

@Preview(name = "AdGuard Home · account off", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardHomeOffPreview() = PreviewHome(previewHomeState.copy(accountOn = false))

@Preview(name = "AdGuard Home · the server filters nothing · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard Home · the server filters nothing · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardHomeNothingOnPreview() =
    PreviewHome(previewHomeState.copy(servers = previewServers.map { it.copy(filtersNothing = it.id == "s1") }))

@Preview(name = "AdGuard Home · device takes only DoH with a password · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard Home · device takes only DoH with a password · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardHomeClosedPreview() =
    PreviewHome(previewHomeState.copy(devices = previewHomeState.devices?.map { it.copy(dohPassword = true, dohPasswordOnly = true) }))

@Preview(name = "AdGuard Home · the month is used up · light", showBackground = true, heightDp = 1900)
@Preview(name = "AdGuard Home · the month is used up · dark", showBackground = true, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardHomeUsedUpPreview() = PreviewHome(
    previewHomeState.copy(
        overview = previewHomeState.overview?.copy(requests = AdGuardUsage(300_000, 300_000)),
        month = AdGuardMonth(AdGuardRequestLimit.UsedUp, LocalDate.of(2027, 2, 1)),
    ),
)

@Preview(name = "AdGuard Home · switching a server off", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardHomeSavingPreview() =
    PreviewHome(previewHomeState.copy(saving = AdGuardProtectionChange(AdGuardProtectionTarget.Server("s1"), on = false)))

@Preview(name = "AdGuard Home · API key", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardHomeKeyPreview() = PreviewHome(
    previewHomeState.copy(
        account = previewHomeState.account?.copy(email = null, hasAdGuardWebApi = false),
        totals = AdGuardHomeTotals(previewStats),
        accountOn = null,
    ),
)

@Preview(name = "AdGuard Home · another provider", showBackground = true, heightDp = 1900)
@Composable
private fun AdGuardHomeOtherProviderPreview() =
    PreviewHome(previewHomeState.copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null)))

@Preview(name = "AdGuard Home · dashboard-only", showBackground = true, heightDp = 1300)
@Composable
private fun AdGuardHomeDashboardOnlyPreview() = PreviewHome(previewHomeState, privateDnsOn = null)

@Preview(name = "AdGuard Home · offline", showBackground = true)
@Composable
private fun AdGuardHomeOfflinePreview() =
    PreviewHome(AdGuardHomeUiState(account = previewHomeState.account, phone = previewHomeState.phone, error = AdGuardLoadError.Offline))
