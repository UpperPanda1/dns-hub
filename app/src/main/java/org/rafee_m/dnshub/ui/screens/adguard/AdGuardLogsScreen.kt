package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFilter
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.plusLogEntries
import org.rafee_m.dnshub.ui.components.DomainTitleText
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.screens.settings.formatRelativeTime
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogMore
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsViewModel

/** How many rows before the end the next page is asked for, so it is usually there before the user is. */
private const val PREFETCH_ROWS = 10

/**
 * The Logs tab of an AdGuard account: what the devices of the chosen server asked for and what happened (screens design
 * §7.13; plan 2026-12-23-adguard-logs, Task 6). Built like the NextDNS Logs tab; a tap opens the details.
 */
@Composable
fun AdGuardLogsScreen(
    onSignInAgain: (AccountId) -> Unit,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) {
    val viewModel: AdGuardLogsViewModel = viewModel(key = "adguard-logs", factory = AdGuardLogsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    var selected by remember { mutableStateOf<AdGuardLogRow?>(null) }
    // Saved over a rotation, forgotten when the tab is left: that tells the two apart, as the list's own place does.
    var shown by rememberSaveable { mutableStateOf(false) }
    // Another account or server while this tab stays open (the error card's "Sign in"): its rows aren't there yet, so this
    // loads them. Before the effect below, which sets `shown`: effects start in this order, and opening must ask once.
    LaunchedEffect(state.account?.id, state.account?.profileId) { if (shown) viewModel.open(restored = true) }
    LaunchedEffect(viewModel) {
        viewModel.open(restored = shown)
        shown = true
    }

    AdGuardLogsContent(
        state = state,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onFilterChange = viewModel::setFilter,
        onLoadMore = viewModel::loadMore,
        onOpen = { selected = it },
        innerPadding = innerPadding,
        onScrollVisibilityChange = onScrollVisibilityChange,
    )
    selected?.let { row ->
        AdGuardLogDetailsSheet(
            row = row,
            names = state.names,
            serverName = state.account?.profileName,
            onDismiss = { selected = null },
        )
    }
}

@Composable
fun AdGuardLogsContent(
    state: AdGuardLogsUiState,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onFilterChange: (AdGuardLogFilter) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (AdGuardLogRow) -> Unit,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    onScrollVisibilityChange: (Boolean) -> Unit = {},
) {
    SettingsScreenScaffold(
        onBack = null,
        title = stringResource(R.string.logs),
        description = state.account?.let { stringResource(R.string.adguard_devices_server, it.profileName ?: it.profileId.orEmpty()) }
            .orEmpty(),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        innerPadding = innerPadding,
        onScrollVisibilityChange = onScrollVisibilityChange,
        showTopBar = false,
    ) {
        item(key = "filter") { FilterChips(state.filter, onFilterChange) }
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
        if (state.loaded) endOfListItems(state, onLoadMore)
    }
}

/** One choice of two, so a group of selectable chips: TalkBack says "selected, 1 of 2". */
@Composable
private fun FilterChips(filter: AdGuardLogFilter, onFilterChange: (AdGuardLogFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.selectableGroup().padding(bottom = 8.dp),
    ) {
        AdGuardLogFilter.entries.forEach { choice ->
            val chosen = choice == filter
            FilterChip(
                selected = chosen,
                onClick = { onFilterChange(choice) },
                label = {
                    Text(
                        stringResource(
                            when (choice) {
                                AdGuardLogFilter.All -> R.string.adguard_logs_filter_all
                                AdGuardLogFilter.Blocked -> R.string.adguard_logs_blocked
                            },
                        ),
                    )
                },
                // The check mark as well as the colour says which one is on.
                leadingIcon = if (chosen) {
                    { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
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

private fun LazyListScope.endOfListItems(state: AdGuardLogsUiState, onLoadMore: () -> Unit) {
    state.empty?.let { filter ->
        item(key = "empty") {
            AdGuardNoticeCard(
                stringResource(
                    when (filter) {
                        AdGuardLogFilter.All -> R.string.adguard_logs_empty
                        AdGuardLogFilter.Blocked -> R.string.adguard_logs_none_blocked
                    },
                ),
                Icons.Filled.Info,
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

private val previewState = AdGuardLogsUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
    rows = previewLogRows,
    names = previewLogNames,
    pages = 1,
    loaded = true,
)

@Composable
private fun PreviewContent(state: AdGuardLogsUiState) = AdnsTheme {
    AdGuardLogsContent(state, onRefresh = {}, onSignInAgain = {}, onFilterChange = {}, onLoadMore = {}, onOpen = {})
}

@Preview(name = "AdGuard logs · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard logs · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsPreview() = PreviewContent(previewState.copy(more = AdGuardLogMore.Loading))

@Preview(name = "AdGuard logs · blocked, retry · light", showBackground = true)
@Preview(name = "AdGuard logs · blocked, retry · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsBlockedPreview() = PreviewContent(
    previewState.copy(
        filter = AdGuardLogFilter.Blocked,
        rows = previewLogRows.filter { it.newest.result == AdGuardLogResult.Blocked },
        more = AdGuardLogMore.Failed,
    ),
)

@Preview(name = "AdGuard logs · empty · light", showBackground = true)
@Preview(name = "AdGuard logs · empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsEmptyPreview() = PreviewContent(previewState.copy(rows = emptyList()))

@Preview(name = "AdGuard logs · nothing in the newest · light", showBackground = true)
@Preview(name = "AdGuard logs · nothing in the newest · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsPausedPreview() = PreviewContent(
    previewState.copy(filter = AdGuardLogFilter.Blocked, rows = emptyList(), more = AdGuardLogMore.Paused),
)

@Preview(name = "AdGuard logs · offline · light", showBackground = true)
@Preview(name = "AdGuard logs · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogsOfflinePreview() = PreviewContent(
    previewState.copy(rows = emptyList(), loaded = false, error = AdGuardLoadError.Offline),
)

@Preview(name = "AdGuard logs · 200 % font", showBackground = true, heightDp = 1600, fontScale = 2f)
@Composable
private fun AdGuardLogsLargeFontPreview() = PreviewContent(previewState)
