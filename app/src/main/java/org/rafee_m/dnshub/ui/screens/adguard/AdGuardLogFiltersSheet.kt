package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.logsShownScope
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogAutoRefresh
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogChoiceKind
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogChoices
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsUiState

/** What the sheet can do; one object, because every page takes some of it. */
internal class AdGuardLogSheetActions(
    val onDraft: (AdGuardLogFilter) -> Unit,
    val onLoadChoices: (AdGuardLogChoiceKind) -> Unit,
    val onGrouped: (Boolean) -> Unit,
    val onAutoRefresh: (AdGuardLogAutoRefresh?) -> Unit,
    val onClose: () -> Unit,
    val onClear: () -> Unit = {},
)

/** The sheet's pages: its start, one per kind of filter, and the refresh interval. */
internal sealed interface AdGuardLogSheetPage {
    data object Start : AdGuardLogSheetPage
    data class Filter(val kind: AdGuardLogFilterKind) : AdGuardLogSheetPage
    data object AutoRefresh : AdGuardLogSheetPage
}

/**
 * All filters of the Logs tab in one bottom sheet (plan 2026-12-23-adguard-log-filters, Task 4). Its start lists each filter with
 * what is chosen; a tap opens that filter's page inside the sheet. Every way of closing it (the button, a swipe, Back) uses
 * what was chosen, so nothing is ever lost, and AdGuard is asked once (F4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardLogFiltersSheet(state: AdGuardLogsUiState, actions: AdGuardLogSheetActions) {
    // The page's name, not the page itself: a String can be saved over a rotation.
    var pageName by rememberSaveable { mutableStateOf("") }
    val page = when (pageName) {
        "" -> AdGuardLogSheetPage.Start
        AUTO_REFRESH -> AdGuardLogSheetPage.AutoRefresh
        else -> AdGuardLogSheetPage.Filter(AdGuardLogFilterKind.valueOf(pageName))
    }
    // Always at full height: a half-open sheet would hide most of a page's choices.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = actions.onClose,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = page == AdGuardLogSheetPage.Start),
    ) {
        BackHandler(enabled = page != AdGuardLogSheetPage.Start) { pageName = "" }
        AdGuardLogSheetContent(
            state = state,
            page = page,
            actions = actions,
            // Slides away first, like a swipe; applied even if the slide is cut short (rotation).
            onShow = { scope.launch { sheetState.hide() }.invokeOnCompletion { actions.onClose() } },
            onPage = { next ->
                pageName = when (next) {
                    AdGuardLogSheetPage.Start -> ""
                    AdGuardLogSheetPage.AutoRefresh -> AUTO_REFRESH
                    is AdGuardLogSheetPage.Filter -> next.kind.name
                }
            },
        )
    }
}

private const val AUTO_REFRESH = "auto-refresh"

@Composable
internal fun AdGuardLogSheetContent(
    state: AdGuardLogsUiState,
    page: AdGuardLogSheetPage,
    actions: AdGuardLogSheetActions,
    onShow: () -> Unit,
    onPage: (AdGuardLogSheetPage) -> Unit,
) {
    val draft = state.draft ?: return
    val onBack = { onPage(AdGuardLogSheetPage.Start) }
    when (page) {
        AdGuardLogSheetPage.Start -> StartPage(state, draft, actions, onShow, onPage)
        AdGuardLogSheetPage.AutoRefresh -> AutoRefreshPage(state.autoRefresh, actions.onAutoRefresh, onBack)
        is AdGuardLogSheetPage.Filter -> when (page.kind) {
            AdGuardLogFilterKind.Period -> AdGuardLogPeriodPage(draft.period, state.ranges, { actions.onDraft(draft.copy(period = it)) }, onBack)
            else -> AdGuardFilterChoicePage(
                kind = page.kind,
                draft = draft,
                currentServer = state.account?.profileId.orEmpty(),
                choices = state.choices,
                onDraft = actions.onDraft,
                onLoadChoices = actions.onLoadChoices,
                onBack = onBack,
            )
        }
    }
}

@Composable
private fun StartPage(
    state: AdGuardLogsUiState,
    draft: AdGuardLogFilter,
    actions: AdGuardLogSheetActions,
    onShow: () -> Unit,
    onPage: (AdGuardLogSheetPage) -> Unit,
) {
    val kinds = AdGuardLogFilterKind.entries
    SheetList {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                SheetTitle(stringResource(R.string.adguard_logs_filters), Modifier.weight(1f))
                if (draft.count > 0) {
                    TextButton(onClick = { actions.onDraft(AdGuardLogFilter(status = draft.status, search = draft.search)) }) {
                        Text(stringResource(R.string.adguard_logs_reset))
                    }
                }
            }
        }
        itemsIndexed(kinds, key = { _, kind -> kind.name }) { index, kind ->
            // Greyed out with the reason, not hidden: a missing filter would look like a fault (F3).
            val available = state.websiteLog || (kind != AdGuardLogFilterKind.Companies && kind != AdGuardLogFilterKind.Categories)
            val own = if (kind == AdGuardLogFilterKind.Servers) state.account?.profileName else null
            Column(Modifier.padding(bottom = 4.dp).unavailable(!available)) {
                NavigationSettingRow(
                    title = stringResource(kind.title()),
                    description = if (available) {
                        draft.chosenText(kind) ?: own ?: stringResource(kind.allLabel())
                    } else {
                        stringResource(R.string.adguard_logs_website_only)
                    },
                    position = segmentPosition(index, kinds.size),
                    enabled = available,
                    trailing = { if (available) SheetChevron() },
                    onClick = { onPage(AdGuardLogSheetPage.Filter(kind)) },
                )
            }
        }
        item(key = "reading") {
            val fixedEnd = (draft.period as? AdGuardLogPeriod.Between)?.toMillis != null
            val canRefresh = state.websiteLog && !fixedEnd
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ToggleSettingRow(
                    title = stringResource(R.string.adguard_logs_group),
                    description = stringResource(R.string.adguard_logs_group_description),
                    checked = state.grouped,
                    position = segmentPosition(0, 3),
                    toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                    onCheckedChange = actions.onGrouped,
                )
                Column(Modifier.unavailable(!canRefresh)) {
                    NavigationSettingRow(
                        title = stringResource(R.string.adguard_logs_auto_refresh),
                        description = when {
                            !state.websiteLog -> stringResource(R.string.adguard_logs_website_only)
                            fixedEnd -> stringResource(R.string.adguard_logs_auto_refresh_fixed)
                            else -> state.autoRefresh?.let { autoRefreshText(it) } ?: stringResource(R.string.adguard_logs_auto_refresh_off)
                        },
                        position = segmentPosition(1, 3),
                        enabled = canRefresh,
                        trailing = { if (canRefresh) SheetChevron() },
                        onClick = { onPage(AdGuardLogSheetPage.AutoRefresh) },
                    )
                }
                // Not a filter: it says whose log, whatever else is filtered.
                AdGuardClearRow(
                    AdGuardClearWhat.Logs,
                    position = segmentPosition(2, 3),
                    enabled = true,
                    description = when (val scope = draft.clearScope(state.account)) {
                        is AdGuardClearScope.Server -> stringResource(R.string.adguard_logs_clear_server, scope.name)
                        else -> stringResource(R.string.adguard_logs_clear_account)
                    },
                    onClick = actions.onClear,
                )
            }
        }
        item(key = "show") {
            Button(
                onClick = onShow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 52.dp),
            ) {
                Text(
                    text = stringResource(R.string.adguard_logs_show),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/** What "Clear logs" here is about; see [logsShownScope]. */
internal fun AdGuardLogFilter.clearScope(account: Account?): AdGuardClearScope {
    val serverId = account?.profileId ?: return AdGuardClearScope.Account
    return logsShownScope(servers, AdGuardClearScope.Server(serverId, account.profileName ?: serverId), website = account.hasAdGuardWebApi)
}

@Composable
private fun AutoRefreshPage(current: AdGuardLogAutoRefresh?, onChange: (AdGuardLogAutoRefresh?) -> Unit, onBack: () -> Unit) {
    val choices = listOf<AdGuardLogAutoRefresh?>(null) + AdGuardLogAutoRefresh.entries
    SheetList {
        item(key = "title") { PageTitle(stringResource(R.string.adguard_logs_auto_refresh), onBack) }
        item(key = "note") {
            Text(
                text = stringResource(R.string.adguard_logs_auto_refresh_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
            )
        }
        itemsIndexed(choices, key = { _, choice -> choice?.name ?: "off" }) { index, choice ->
            Column(Modifier.padding(bottom = 4.dp)) {
                RadioSettingRow(
                    title = choice?.let { autoRefreshText(it) } ?: stringResource(R.string.adguard_logs_auto_refresh_off),
                    selected = choice == current,
                    position = segmentPosition(index, choices.size),
                    radio = { selected, onClick -> RadioButton(selected = selected, onClick = onClick) },
                    onClick = { onChange(choice) },
                )
            }
        }
    }
}

// --- Previews (not seen on a phone) ---

@Composable
private fun PreviewSheet(state: AdGuardLogsUiState, page: AdGuardLogSheetPage) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardLogSheetContent(state, page, AdGuardLogSheetActions({}, {}, {}, {}, {}), onShow = {}, onPage = {})
    }
}

private val previewSheetState = previewLogState.copy(
    draft = previewLogFilter,
    choices = mapOf(
        AdGuardLogChoiceKind.Countries to AdGuardLogChoices.Ready(
            listOf(AdGuardLogChoice("US", requests = 5_208), AdGuardLogChoice("QN", requests = 3_618), AdGuardLogChoice("UNKNOWN_COUNTRY", requests = 1_160)),
        ),
    ),
)

@Preview(name = "AdGuard log filters · light", heightDp = 900)
@Preview(name = "AdGuard log filters · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogFiltersPreview() = PreviewSheet(previewSheetState, AdGuardLogSheetPage.Start)

@Preview(name = "AdGuard log filters · API key · light", heightDp = 900)
@Preview(name = "AdGuard log filters · API key · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogFiltersKeyPreview() = PreviewSheet(previewSheetState.copy(websiteLog = false), AdGuardLogSheetPage.Start)

@Preview(name = "AdGuard log filters · country · light")
@Preview(name = "AdGuard log filters · country · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogCountriesPreview() = PreviewSheet(previewSheetState, AdGuardLogSheetPage.Filter(AdGuardLogFilterKind.Countries))

@Preview(name = "AdGuard log filters · period · light")
@Preview(name = "AdGuard log filters · period · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogPeriodPreview() = PreviewSheet(previewSheetState, AdGuardLogSheetPage.Filter(AdGuardLogFilterKind.Period))

@Preview(name = "AdGuard log filters · 200 % font", heightDp = 1600, fontScale = 2f)
@Composable
private fun AdGuardLogFiltersLargeFontPreview() = PreviewSheet(previewSheetState, AdGuardLogSheetPage.Start)
