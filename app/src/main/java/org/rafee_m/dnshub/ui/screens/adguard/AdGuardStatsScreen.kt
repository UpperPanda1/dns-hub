package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsBlocked
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsClient
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsEmpty
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsViewModel

/** The tab's ViewModel, also set by Home before it opens this tab. */
internal const val ADGUARD_STATS_KEY = "adguard-stats"

/** What the page's buttons do; one object, because it is passed through several composables. */
internal class AdGuardStatsActions(
    val onSpan: (AdGuardStatsSpan) -> Unit,
    val onOpenFilters: () -> Unit,
    val onFilter: (AdGuardLogFilter) -> Unit,
    val onRefresh: () -> Unit,
    val onSignInAgain: () -> Unit,
    val onPick: (AdGuardStatsPick) -> Unit,
)

/**
 * The Stats tab of an AdGuard account (screens design §7.12; plan 2026-12-23-adguard-stats, Task 5). A tap on a number opens the
 * Logs tab with exactly those requests.
 *
 * @param scrollState kept by the caller, so the page is where it was after a look at the Logs tab.
 * @param onOpenLogs shows the Logs tab, whose filter is set already.
 */
@Composable
fun AdGuardStatsScreen(
    onSignInAgain: (AccountId) -> Unit,
    onOpenLogs: () -> Unit,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: LazyListState = rememberLazyListState(),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) {
    val viewModel: AdGuardStatsViewModel = viewModel(key = ADGUARD_STATS_KEY, factory = AdGuardStatsViewModel.Factory)
    // The Logs tab's own ViewModel: same key, same owner (the activity).
    val logs: AdGuardLogsViewModel = viewModel(key = ADGUARD_LOGS_KEY, factory = AdGuardLogsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    // As in the Logs tab: saved over a rotation, forgotten when the tab is left, which tells the two apart.
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.account?.id, state.account?.profileId) { if (shown) viewModel.open(restored = true) }
    LaunchedEffect(viewModel) {
        viewModel.open(restored = shown)
        shown = true
    }

    AdGuardStatsContent(
        state = state,
        actions = remember(viewModel, logs, onOpenLogs, onSignInAgain) {
            AdGuardStatsActions(
                onSpan = viewModel::setSpan,
                onOpenFilters = viewModel::openFilters,
                onFilter = viewModel::setFilter,
                onRefresh = viewModel::refresh,
                onSignInAgain = { viewModel.state.value.account?.id?.let(onSignInAgain) },
                onPick = { pick ->
                    viewModel.logFilter(pick)?.let { filter ->
                        logs.show(filter)
                        onOpenLogs()
                    }
                },
            )
        },
        innerPadding = innerPadding,
        scrollState = scrollState,
        onScrollVisibilityChange = onScrollVisibilityChange,
    )
    if (state.draft != null) {
        AdGuardStatsFiltersSheet(state, viewModel::changeDraft, viewModel::loadChoices, viewModel::closeFilters)
    }
}

@Composable
internal fun AdGuardStatsContent(
    state: AdGuardStatsUiState,
    actions: AdGuardStatsActions,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: LazyListState = rememberLazyListState(),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) = SettingsScreenScaffold(
    onBack = null,
    title = stringResource(R.string.stats),
    description = state.account?.let { account ->
        // Whose requests are counted: with a server filter not (only) the server being configured.
        val server = state.filter.chosenText(AdGuardLogFilterKind.Servers) ?: account.profileName ?: account.profileId.orEmpty()
        stringResource(R.string.adguard_devices_server, server)
    }.orEmpty(),
    refreshing = state.refreshing,
    onRefresh = actions.onRefresh,
    innerPadding = innerPadding,
    onScrollVisibilityChange = onScrollVisibilityChange,
    showTopBar = false,
    scrollState = scrollState,
) {
    item(key = "filter") { StatsFilterBar(state, actions) }
    // Zeros of the question before are no reason to show an empty page's cards while the next one is read.
    val stats = state.stats?.takeIf { it.requests > 0 }
    adGuardLoadStateItems(
        loading = state.loading && stats == null,
        error = state.error,
        onRetry = actions.onRefresh,
        onSignInAgain = actions.onSignInAgain,
    )
    state.empty?.let { why -> item(key = "empty") { EmptyNotice(why, actions) } }
    // The numbers of the question before lead nowhere, and then they aren't buttons either.
    if (stats != null) statsCards(state, stats, actions.onPick.takeUnless { state.outdated })
}

/** The website's cards in its order. An empty one is left out: it would only repeat that nothing happened. */
private fun LazyListScope.statsCards(state: AdGuardStatsUiState, stats: AdGuardStats, onPick: ((AdGuardStatsPick) -> Unit)?) {
    // Dimmed while these are still the numbers of the period or filter chosen before.
    val dimmed = state.outdated
    card(dimmed, "total") { AdGuardStatsTotalCard(stats, onPick) }
    listCard(dimmed, stats.contents, "contents") { AdGuardStatsListCard(R.string.adguard_stats_contents, contentRows(stats), onPick) }
    listCard(dimmed, stats.companies, "companies") {
        AdGuardStatsListCard(R.string.adguard_stats_companies, companyRows(stats.companies, state.website), onPick)
    }
    listCard(dimmed, stats.countries, "destinations") { AdGuardStatsListCard(R.string.adguard_stats_destinations, destinationRows(stats.countries), onPick) }
    listCard(dimmed, stats.domains, "domains") { AdGuardStatsListCard(R.string.adguard_stats_domains, domainRows(stats.domains), onPick) }
    listCard(dimmed, stats.categories, "categories") {
        AdGuardStatsListCard(R.string.adguard_stats_categories, categoryRows(stats, state.website), onPick)
    }
    // The official API has neither clients nor encryption, so there `null` doesn't mean "failed".
    if (!stats.clients.isNullOrEmpty()) card(dimmed, "clients") { AdGuardStatsListCard(R.string.adguard_stats_clients, clientRows(stats), onPick) }
    listCard(dimmed, stats.blocklists, "blocklists") {
        AdGuardStatsListCard(R.string.adguard_stats_blocklists, blocklistRows(stats, state.blocklists), onPick)
    }
    stats.encrypted?.let { encrypted -> card(dimmed, "encrypted") { AdGuardStatsEncryptedCard(encrypted, stats.requests) } }
    if (!state.website) {
        card(dimmed, "website-only") { AdGuardNoticeCard(stringResource(R.string.adguard_stats_website_only), Icons.Filled.Info) }
    }
}

private fun LazyListScope.card(dimmed: Boolean, key: String, content: @Composable () -> Unit) = item(key = key, contentType = key) {
    Box(Modifier.padding(bottom = 16.dp).alpha(if (dimmed) 0.5f else 1f)) { content() }
}

private fun LazyListScope.listCard(dimmed: Boolean, rows: List<*>?, key: String, content: @Composable () -> Unit) {
    if (rows == null || rows.isNotEmpty()) card(dimmed, key, content)
}

/** The period, the filter button, and which filters are set: always there, also while nothing could be read. */
@Composable
private fun StatsFilterBar(state: AdGuardStatsUiState, actions: AdGuardStatsActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdGuardSpanMenu(state.span, actions.onSpan, Modifier.weight(1f))
            FilterButton(state.filter.count, actions.onOpenFilters)
        }
        if (state.filter.count > 0) SetFilters(state.filter, actions.onFilter)
        // Its place is always there, so the cards don't jump.
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            if (state.outdated) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** The period of the Stats tab and of Home's numbers. */
@Composable
internal fun AdGuardSpanMenu(span: AdGuardStatsSpan, onSpan: (AdGuardStatsSpan) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(span.label()), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AdGuardStatsSpan.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(choice.label())) },
                    trailingIcon = if (choice == span) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSpan(choice)
                    },
                    modifier = Modifier.semantics { selected = choice == span },
                )
            }
        }
    }
}

internal fun AdGuardStatsSpan.label(): Int = when (this) {
    AdGuardStatsSpan.Hour1 -> R.string.adguard_stats_last_hour
    AdGuardStatsSpan.Hours24 -> R.string.adguard_stats_last_24_hours
    AdGuardStatsSpan.Days7 -> R.string.adguard_stats_last_7_days
    AdGuardStatsSpan.Days30 -> R.string.adguard_stats_last_30_days
    AdGuardStatsSpan.Days90 -> R.string.adguard_stats_last_90_days
}

@Composable
private fun EmptyNotice(why: AdGuardStatsEmpty, actions: AdGuardStatsActions) {
    val (text, action) = when (why) {
        AdGuardStatsEmpty.NothingInPeriod -> R.string.adguard_stats_empty to R.string.adguard_stats_last_90_days
        AdGuardStatsEmpty.NothingYet -> R.string.adguard_stats_empty to null
        AdGuardStatsEmpty.NothingFound -> R.string.adguard_logs_nothing_found to R.string.adguard_logs_reset
        AdGuardStatsEmpty.StatisticsOff -> R.string.adguard_stats_off to null
    }
    AdGuardNoticeCard(
        text = stringResource(text),
        icon = Icons.Filled.Info,
        actionLabel = action?.let { stringResource(it) },
        onAction = when (why) {
            AdGuardStatsEmpty.NothingInPeriod -> { { actions.onSpan(AdGuardStatsSpan.Days90) } }
            AdGuardStatsEmpty.NothingFound -> { { actions.onFilter(AdGuardLogFilter()) } }
            AdGuardStatsEmpty.NothingYet, AdGuardStatsEmpty.StatisticsOff -> null
        },
    )
}

// --- Previews (not seen on a phone) ---

internal val previewStats: AdGuardStats = run {
    val hour = 3_600_000L
    val now = System.currentTimeMillis() / hour * hour
    val requests = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 93, 43, 156, 63, 110, 9, 4, 56, 189, 131, 60, 20, 0)
    AdGuardStats(
        span = AdGuardStatsSpan.Hours24,
        points = requests.mapIndexed { i, count -> AdGuardStatsPoint(now - (24 - i) * hour, count.toLong(), if (count > 100) 9L else 0L) },
        contents = listOf(219L, 12L, 24L, 111L, 566L).mapIndexed { i, count -> AdGuardStatsContent(AdGuardLogContent.entries[i], count) },
        companies = listOf(
            AdGuardStatsRow("meta", "Meta Platforms, Inc.", 238, 0),
            AdGuardStatsRow("google", "Google", 190, 31),
            AdGuardStatsRow("proton.me", null, 49, 0),
        ),
        countries = listOf(
            AdGuardStatsRow("US", null, 302, 5), AdGuardStatsRow(UNKNOWN_COUNTRY, null, 167, 0), AdGuardStatsRow("QN", null, 81, 31),
        ),
        domains = listOf(
            AdGuardStatsRow("example.com", "example.com", 174, 0),
            AdGuardStatsRow("a-very-long-subdomain.with-many-parts.example.org", null, 40, 31),
        ),
        categories = listOf(AdGuardStatsBlocked("dating", 12)),
        clients = listOf(AdGuardStatsClient(64500, "Example Network with a long name, 5th floor", "DE", 691, 36)),
        blocklists = listOf(AdGuardStatsBlocked("f1", 36)),
        encrypted = 930,
    )
}

internal val previewStatsState = AdGuardStatsUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true, hasAdGuardWebApi = true),
    stats = previewStats,
    blocklists = mapOf("f1" to "AdGuard DNS filter"),
)

@Composable
private fun PreviewStats(state: AdGuardStatsUiState) = AdnsTheme {
    AdGuardStatsContent(state, AdGuardStatsActions({}, {}, {}, {}, {}, {}))
}

@Preview(name = "AdGuard stats · light", showBackground = true, heightDp = 2800)
@Preview(name = "AdGuard stats · dark", showBackground = true, heightDp = 2800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardStatsPreview() = PreviewStats(previewStatsState)

@Preview(name = "AdGuard stats · API key, a failed card · light", showBackground = true, heightDp = 2400)
@Preview(name = "AdGuard stats · API key, a failed card · dark", showBackground = true, heightDp = 2400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardStatsKeyPreview() = PreviewStats(
    previewStatsState.copy(
        account = previewStatsState.account?.copy(hasAdGuardWebApi = false),
        stats = previewStats.copy(companies = listOf(AdGuardStatsRow(null, "Google", 190, 5)), domains = null, clients = null, encrypted = null),
    ),
)

@Preview(name = "AdGuard stats · another period on its way, filters · light", showBackground = true)
@Preview(name = "AdGuard stats · another period on its way, filters · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardStatsOutdatedPreview() = PreviewStats(
    previewStatsState.copy(
        span = AdGuardStatsSpan.Days7,
        filter = AdGuardLogFilter(devices = mapOf("d1" to "Pixel 9"), countries = setOf("US")),
        outdated = true,
        loading = true,
    ),
)

@Preview(name = "AdGuard stats · nothing in 24 hours · light", showBackground = true)
@Preview(name = "AdGuard stats · nothing in 24 hours · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardStatsEmptyPreview() = PreviewStats(previewStatsState.copy(stats = AdGuardStats(AdGuardStatsSpan.Hours24, emptyList())))

@Preview(name = "AdGuard stats · offline", showBackground = true)
@Composable
private fun AdGuardStatsErrorPreview() = PreviewStats(previewStatsState.copy(stats = null, error = AdGuardLoadError.Offline))

@Preview(name = "AdGuard stats · 200 % font", showBackground = true, heightDp = 5200, fontScale = 2f)
@Composable
private fun AdGuardStatsLargeFontPreview() = PreviewStats(previewStatsState)
