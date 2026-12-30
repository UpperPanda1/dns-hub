package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.plusLogEntries
import org.rafee_m.dnshub.ui.components.DomainTitleText
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.TabSnackbarHost
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.screens.settings.formatRelativeTime
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogAutoRefresh
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogEmpty
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogMore
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsViewModel

/** Shared with the Stats tab, which sets the filter before it opens this one. */
internal const val ADGUARD_LOGS_KEY = "adguard-logs"

/** How many rows before the end the next page is asked for, so it is usually there before the user is. */
private const val PREFETCH_ROWS = 10

/**
 * The Logs tab of an AdGuard account: what the devices of the chosen server asked for and what happened (screens design
 * §7.13; plan 2026-12-23-adguard-logs, Task 6). Built like the NextDNS Logs tab; a tap opens the details.
 */
@Composable
fun AdGuardLogsScreen(
    onSignInAgain: (AccountId) -> Unit,
    onOpenCategory: (String) -> Unit,
    onOpenAccount: () -> Unit,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) {
    val viewModel: AdGuardLogsViewModel = viewModel(key = ADGUARD_LOGS_KEY, factory = AdGuardLogsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val rules: AdGuardLogRuleViewModel = viewModel(key = "adguard-log-rule", factory = AdGuardLogRuleViewModel.Factory)
    val clear = adGuardClearViewModel("logs")
    val snackbarHostState = remember { SnackbarHostState() }
    // Saved over a rotation, forgotten when the tab is left: that tells the two apart, as the list's own place does.
    var shown by rememberSaveable { mutableStateOf(false) }
    // Another account or server while this tab stays open (the error card's "Sign in"): its rows aren't there yet, so this
    // loads them. Before the effect below, which sets `shown`: effects start in this order, and opening must ask once.
    LaunchedEffect(state.account?.id, state.account?.profileId) { if (shown) viewModel.open(restored = true) }
    LaunchedEffect(viewModel) {
        viewModel.open(restored = shown)
        shown = true
    }
    // Auto refresh runs only while the tab is on screen (this effect ends with it) and the app is in front: repeatOnLifecycle
    // cancels its block when the app goes to the background and starts it again when it comes back.
    // https://developer.android.com/topic/libraries/architecture/coroutines#restart
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepFresh() }
    }

    AdGuardLogsContent(
        state = state,
        barActions = remember(viewModel) {
            AdGuardLogBarActions(
                onSearch = viewModel::setSearch,
                onSearchNow = viewModel::searchNow,
                onStatus = viewModel::setStatus,
                onOpenFilters = viewModel::openFilters,
                onFilter = viewModel::setFilter,
            )
        },
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onLoadMore = viewModel::loadMore,
        onSeen = viewModel::consumeUnseen,
        onOpen = rules::open,
        onOpenAccount = onOpenAccount,
        snackbarHostState = snackbarHostState,
        innerPadding = innerPadding,
        onScrollVisibilityChange = onScrollVisibilityChange,
    )
    if (state.draft != null) {
        AdGuardLogFiltersSheet(
            state = state,
            actions = remember(viewModel) {
                AdGuardLogSheetActions(
                    onDraft = viewModel::changeDraft,
                    onLoadChoices = viewModel::loadChoices,
                    onGrouped = viewModel::setGrouped,
                    onAutoRefresh = viewModel::setAutoRefresh,
                    onClose = viewModel::closeFilters,
                    onClear = {
                        // What the sheet shows is meant, so its choice is taken over and the question stands over the list it is about.
                        viewModel.closeFilters()
                        val shownNow = viewModel.state.value
                        clear.ask(AdGuardClearWhat.Logs, shownNow.filter.clearScope(shownNow.account))
                    },
                )
            },
        )
    }
    AdGuardLogRuleHost(rules, state.names, state.account, snackbarHostState, onOpenCategory)
    AdGuardClearHost(clear, snackbarHostState, onCleared = viewModel::refresh)
}

@Composable
internal fun AdGuardLogsContent(
    state: AdGuardLogsUiState,
    barActions: AdGuardLogBarActions,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onLoadMore: () -> Unit,
    onSeen: () -> Unit,
    onOpen: (AdGuardLogRow) -> Unit,
    onOpenAccount: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    innerPadding: PaddingValues = PaddingValues(0.dp),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) {
    val listState = rememberLazyListState()
    // derivedStateOf: scrolling changes the index all the time, but this recomposes only when the answer changes.
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex <= HEADER_ITEMS } }
    LaunchedEffect(state.unseen, atTop) { if (state.unseen && atTop) onSeen() }
    Box {
        SettingsScreenScaffold(
            onBack = null,
            title = stringResource(R.string.logs),
            description = state.account?.let { account ->
                // Whose requests these are: with a server filter not (only) the server being configured.
                val shownServer = state.filter.chosenText(AdGuardLogFilterKind.Servers) ?: account.profileName ?: account.profileId.orEmpty()
                stringResource(R.string.adguard_devices_server, shownServer)
            }.orEmpty(),
            refreshing = state.refreshing,
            onRefresh = onRefresh,
            innerPadding = innerPadding,
            onScrollVisibilityChange = onScrollVisibilityChange,
            showTopBar = false,
            scrollState = listState,
        ) {
            item(key = "filter") { AdGuardLogFilterBar(state, barActions) }
            state.gap?.let { gap -> item(key = "gap") { AdGuardLogGapNotice(gap, state.keeping, onOpenAccount) } }
            adGuardLoadStateItems(
                loading = state.loading && state.rows.isEmpty(),
                error = state.error,
                onRetry = onRefresh,
                onSignInAgain = onSignInAgain,
            )
            itemsIndexed(state.rows, key = { _, row -> row.key }, contentType = { _, _ -> "request" }) { index, row ->
                if (index >= state.rows.size - PREFETCH_ROWS) {
                    // Depends on the pages read, not on the number of rows: a page can fold into the last row and add none.
                    LaunchedEffect(state.pages, state.more) {
                        if (state.more == AdGuardLogMore.Idle) onLoadMore()
                    }
                }
                Column(Modifier.padding(bottom = 4.dp)) {
                    LogRow(row, state.names, segmentPosition(index, state.rows.size), onClick = { onOpen(row) })
                }
            }
            if (state.loaded) endOfListItems(state, onLoadMore, onReset = { barActions.onFilter(AdGuardLogFilter()) })
        }
        NewRequestsButton(
            visible = state.unseen && !atTop,
            listState = listState,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
        )
        TabSnackbarHost(snackbarHostState, innerPadding, Modifier.align(Alignment.BottomCenter))
    }
}

/** The title, the server and the filter bar: while one of them is the first visible item, the newest rows are in sight. */
private const val HEADER_ITEMS = 2

/** New requests came in above while the user reads further down: the list doesn't move, this button goes there. */
@Composable
private fun NewRequestsButton(visible: Boolean, listState: LazyListState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Button(
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            elevation = ButtonDefaults.elevatedButtonElevation(),
        ) {
            Icon(Icons.Filled.ArrowUpward, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.adguard_logs_new))
        }
    }
}

@Composable
private fun LogRow(row: AdGuardLogRow, names: AdGuardLogNames, position: SegmentPosition, onClick: () -> Unit) {
    val entry = row.newest
    val context = LocalContext.current
    // "Processed" is what 97 % of the rows are, so only the others say what happened; always as a word, not only a colour.
    val result = listOfNotNull(
        entry.result.takeIf { it != AdGuardLogResult.Processed }?.let { stringResource(it.label()) },
        logReason(entry, names),
    ).joinToString(" · ")
    val origin = listOfNotNull(
        logDevice(entry, names),
        formatRelativeTime(context, entry.timeMillis),
        row.entries.size.takeIf { it > 1 }?.let { pluralStringResource(R.plurals.adguard_logs_requests, it, it) },
    ).joinToString(" · ")
    ResourceSettingRow(
        title = entry.domain,
        titleContent = {
            // A long name is cut at its start: the end says whose site it is.
            DomainTitleText(
                domain = entry.domain,
                style = MaterialTheme.typography.titleMedium,
                overflow = TextOverflow.StartEllipsis,
            )
        },
        description = listOf(result, origin).filter(String::isNotEmpty).joinToString("\n"),
        position = position,
        indicatorColor = if (entry.result == AdGuardLogResult.Blocked) MaterialTheme.colorScheme.error else null,
        leading = { LetterBadge(logBadgeName(entry.domain), Modifier.size(28.dp)) },
        onClick = onClick,
    )
}

private fun LazyListScope.endOfListItems(state: AdGuardLogsUiState, onLoadMore: () -> Unit, onReset: () -> Unit) {
    state.empty?.let { why ->
        item(key = "empty") {
            val resettable = why == AdGuardLogEmpty.NothingFound
            AdGuardNoticeCard(
                text = stringResource(
                    when (why) {
                        // An API key can't see whether logging is on, so the page says that it may not be.
                        AdGuardLogEmpty.NothingYet ->
                            if (state.keeping?.logging == true) R.string.adguard_logs_empty else R.string.adguard_logs_empty_unknown
                        AdGuardLogEmpty.NothingBlocked -> R.string.adguard_logs_none_blocked
                        AdGuardLogEmpty.NothingFound -> R.string.adguard_logs_nothing_found
                    },
                ),
                icon = Icons.Filled.Info,
                actionLabel = if (resettable) stringResource(R.string.adguard_logs_reset) else null,
                onAction = if (resettable) onReset else null,
            )
        }
    }
    when (state.more) {
        AdGuardLogMore.Idle, AdGuardLogMore.End -> Unit
        AdGuardLogMore.Loading -> item(key = "more") {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
        AdGuardLogMore.Failed -> item(key = "more") {
            Column(Modifier.padding(top = 8.dp)) {
                AdGuardNoticeCard(
                    text = stringResource(R.string.adguard_logs_more_failed),
                    icon = Icons.Filled.ErrorOutline,
                    actionLabel = stringResource(R.string.retry),
                    onAction = onLoadMore,
                )
            }
        }
        AdGuardLogMore.Paused -> item(key = "more") {
            Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.rows.isEmpty()) {
                    AdGuardNoticeCard(stringResource(R.string.adguard_logs_none_in_newest), Icons.Filled.Info)
                }
                OutlinedButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.adguard_logs_more))
                }
            }
        }
    }
}

// --- Previews (not seen on a phone) ---

internal val previewLogRows: List<AdGuardLogRow> = run {
    val now = System.currentTimeMillis()
    emptyList<AdGuardLogRow>().plusLogEntries(
        listOf(
            AdGuardLogEntry(now - 2_000, "www.example.com", deviceName = "Pixel 9", requestType = "HTTPS", protocol = "DOT"),
            AdGuardLogEntry(now - 2_100, "www.example.com", deviceName = "Pixel 9", requestType = "A", protocol = "DOT"),
            AdGuardLogEntry(
                now - 120_000, "ads.tracker.example", AdGuardLogResult.Blocked, AdGuardLogSource.Blocklist,
                deviceName = "Pixel 9", blocklistId = "f1", rule = "||ads.tracker.example^",
            ),
            AdGuardLogEntry(now - 180_000, "adult.example", AdGuardLogResult.Blocked, AdGuardLogSource.Adult, deviceName = "Kids’ tablet"),
            AdGuardLogEntry(now - 240_000, "www.google.com", AdGuardLogResult.Modified, AdGuardLogSource.SafeSearch, deviceName = "Kids’ tablet"),
            AdGuardLogEntry(
                now - 7_200_000, "a-very-long-subdomain-name.with-many-parts.cdn.example.org",
                AdGuardLogResult.Unblocked, AdGuardLogSource.UserRule, deviceName = "Living room television",
            ),
        ),
    )
}

internal val previewLogNames = AdGuardLogNames(blocklists = mapOf("f1" to "AdGuard DNS filter"))

internal val previewLogState = AdGuardLogsUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true, hasAdGuardWebApi = true),
    rows = previewLogRows,
    names = previewLogNames,
    pages = 1,
    loaded = true,
    websiteLog = true,
    canGrow = true,
    readAtMillis = System.currentTimeMillis(),
)

internal val previewLogFilter = AdGuardLogFilter(
    status = AdGuardLogResult.Blocked,
    search = "example",
    period = AdGuardLogPeriod.Last(AdGuardLogRange.Days7),
    devices = mapOf("d1" to "Pixel 9", "d2" to "Kids’ tablet"),
    countries = setOf("US"),
)

@Composable
private fun PreviewContent(state: AdGuardLogsUiState) = AdnsTheme {
    AdGuardLogsContent(
        state = state,
        barActions = AdGuardLogBarActions({}, {}, {}, {}, {}),
        onRefresh = {},
        onSignInAgain = {},
        onLoadMore = {},
        onSeen = {},
        onOpen = {},
    )
}

@Preview(name = "AdGuard logs · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard logs · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsPreview() = PreviewContent(previewLogState.copy(more = AdGuardLogMore.Loading))

@Preview(name = "AdGuard logs · filters, auto refresh, retry · light", showBackground = true)
@Preview(name = "AdGuard logs · filters, auto refresh, retry · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsFilteredPreview() = PreviewContent(
    previewLogState.copy(
        filter = previewLogFilter,
        rows = previewLogRows.filter { it.newest.result == AdGuardLogResult.Blocked },
        more = AdGuardLogMore.Failed,
        autoRefresh = AdGuardLogAutoRefresh.Seconds30,
    ),
)

@Preview(name = "AdGuard logs · empty · light", showBackground = true)
@Preview(name = "AdGuard logs · empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsEmptyPreview() = PreviewContent(previewLogState.copy(rows = emptyList()))

@Preview(name = "AdGuard logs · nothing found · light", showBackground = true)
@Preview(name = "AdGuard logs · nothing found · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsNothingFoundPreview() = PreviewContent(previewLogState.copy(filter = previewLogFilter, rows = emptyList()))

@Preview(name = "AdGuard logs · nothing in the newest · light", showBackground = true)
@Preview(name = "AdGuard logs · nothing in the newest · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsPausedPreview() = PreviewContent(previewLogState.copy(rows = emptyList(), more = AdGuardLogMore.Paused))

@Preview(name = "AdGuard logs · offline · light", showBackground = true)
@Preview(name = "AdGuard logs · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsOfflinePreview() = PreviewContent(
    previewLogState.copy(rows = emptyList(), loaded = false, error = AdGuardLoadError.Offline),
)

@Preview(name = "AdGuard logs · 200 % font", showBackground = true, heightDp = 1600, fontScale = 2f)
@Composable
private fun AdGuardLogsLargeFontPreview() = PreviewContent(previewLogState.copy(filter = previewLogFilter))
