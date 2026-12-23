package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.logs.withChosen
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.chosenIds
import org.rafee_m.dnshub.domain.adguard.toggled
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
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
            AdGuardLogFilterKind.Period -> AdGuardLogPeriodPage(draft.period, { actions.onDraft(draft.copy(period = it)) }, onBack)
            else -> ChoicePage(page.kind, state, draft, actions, onBack)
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
                    trailing = { if (available) Chevron() },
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
                    position = segmentPosition(0, 2),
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
                        position = segmentPosition(1, 2),
                        enabled = canRefresh,
                        trailing = { if (canRefresh) Chevron() },
                        onClick = { onPage(AdGuardLogSheetPage.AutoRefresh) },
                    )
                }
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

/** One choice as a page shows it: [label] is what the page's search looks through. */
private data class ChoiceRow(val id: String, val label: String, val requests: Long?)

/** Longer lists get a search field. */
private const val SEARCH_FROM = 12

@Composable
private fun ChoicePage(
    kind: AdGuardLogFilterKind,
    state: AdGuardLogsUiState,
    draft: AdGuardLogFilter,
    actions: AdGuardLogSheetActions,
    onBack: () -> Unit,
) {
    val source = kind.choices()
    // Also when other servers dropped the choices, or after Back and again: the ViewModel asks only if they are missing.
    LaunchedEffect(source, draft.servers) { source?.let(actions.onLoadChoices) }
    val read = if (source == null) AdGuardLogChoices.Ready(emptyList()) else state.choices[source] ?: AdGuardLogChoices.Loading
    val currentServer = state.account?.profileId.orEmpty()
    val chosen = draft.chosenIds(kind, currentServer)
    val rows = (read as? AdGuardLogChoices.Ready)?.let { rowsOf(kind, it.list, draft) }
    var query by rememberSaveable(kind) { mutableStateOf("") }

    SheetList {
        item(key = "title") { PageTitle(stringResource(kind.title()), onBack) }
        when {
            read == AdGuardLogChoices.Loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                }
            }
            rows == null -> item(key = "failed") {
                LoadingError(
                    message = stringResource(R.string.network_error_please_try_again),
                    onAction = { source?.let(actions.onLoadChoices) },
                )
            }
            rows.isEmpty() -> item(key = "none") {
                AdGuardNoticeCard(stringResource(R.string.adguard_logs_choices_none), Icons.Filled.Info)
            }
            else -> choiceItems(
                kind = kind,
                rows = rows,
                chosen = chosen,
                query = query,
                onQuery = { query = it },
                onAll = { actions.onDraft(draft.withAll(kind)) },
                onToggle = { row -> actions.onDraft(draft.toggled(kind, row.id, row.label, currentServer, rows.associate { it.id to it.label })) },
            )
        }
    }
}

private fun LazyListScope.choiceItems(
    kind: AdGuardLogFilterKind,
    rows: List<ChoiceRow>,
    chosen: Set<String>,
    query: String,
    onQuery: (String) -> Unit,
    onAll: () -> Unit,
    onToggle: (ChoiceRow) -> Unit,
) {
    if (rows.size > SEARCH_FROM) item(key = "search") { AdGuardSearchField(query, onQuery) }
    item(key = "all") {
        Column(Modifier.padding(bottom = 12.dp)) {
            CheckRow(stringResource(kind.allLabel()), null, chosen.isEmpty(), segmentPosition(0, 1), onAll)
        }
    }
    if (rows.any { it.requests != null }) {
        item(key = "note") {
            Text(
                text = stringResource(R.string.adguard_logs_counts_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
        }
    }
    val shown = rows.filter { it.label.contains(query.trim(), ignoreCase = true) }
    if (shown.isEmpty()) {
        item(key = "nothing") { AdGuardNoticeCard(stringResource(R.string.adguard_logs_nothing_found), Icons.Filled.Info) }
    }
    itemsIndexed(shown, key = { _, row -> "choice-${row.id}" }) { index, row ->
        val format = remember { NumberFormat.getIntegerInstance() }
        Column(Modifier.padding(bottom = 4.dp)) {
            CheckRow(row.label, row.requests?.let(format::format), row.id in chosen, segmentPosition(index, shown.size)) { onToggle(row) }
        }
    }
}

@Composable
private fun CheckRow(
    title: String,
    description: String?,
    checked: Boolean,
    position: SegmentPosition,
    onToggle: () -> Unit,
) = ToggleSettingRow(
    title = title,
    description = description,
    checked = checked,
    position = position,
    toggle = { value, change -> Checkbox(checked = value, onCheckedChange = change) },
    onCheckedChange = { onToggle() },
)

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

// --- pieces ---

@Composable
internal fun SheetList(content: LazyListScope.() -> Unit) =
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), content = content)

@Composable
private fun SheetTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.Bold,
    modifier = modifier.semantics { heading() },
)

/** A page's title with the way back to the sheet's start. */
@Composable
internal fun PageTitle(text: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.adguard_logs_back))
        }
        SheetTitle(text)
    }
}

/** Greyed out, and said to be unavailable by TalkBack: the row itself shows and says neither. */
private fun Modifier.unavailable(unavailable: Boolean): Modifier =
    if (unavailable) alpha(0.6f).semantics(mergeDescendants = true) { disabled() } else this

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)

// --- which filter a page changes ---

/** What the page has to read first; `null` for the parental categories, which the app knows. */
private fun AdGuardLogFilterKind.choices(): AdGuardLogChoiceKind? = when (this) {
    AdGuardLogFilterKind.Servers -> AdGuardLogChoiceKind.Servers
    AdGuardLogFilterKind.Devices -> AdGuardLogChoiceKind.Devices
    AdGuardLogFilterKind.Countries -> AdGuardLogChoiceKind.Countries
    AdGuardLogFilterKind.Contents -> AdGuardLogChoiceKind.Contents
    AdGuardLogFilterKind.Companies -> AdGuardLogChoiceKind.Companies
    AdGuardLogFilterKind.Period, AdGuardLogFilterKind.Categories -> null
}

@Composable
private fun rowsOf(kind: AdGuardLogFilterKind, read: List<AdGuardLogChoice>, draft: AdGuardLogFilter): List<ChoiceRow> = when (kind) {
    AdGuardLogFilterKind.Period -> emptyList()
    AdGuardLogFilterKind.Servers -> read.map { ChoiceRow(it.id, it.name ?: it.id, it.requests) }
    AdGuardLogFilterKind.Devices -> read.withChosen(draft.devices).map { ChoiceRow(it.id, it.name ?: it.id, it.requests) }
    AdGuardLogFilterKind.Companies -> read.withChosen(draft.companies).map { ChoiceRow(it.id, it.name ?: it.id, it.requests) }
    AdGuardLogFilterKind.Countries ->
        read.withChosen(draft.countries.associateWith { null }).map { ChoiceRow(it.id, logCountry(it.id), it.requests) }
    AdGuardLogFilterKind.Contents -> read.withChosen(draft.contents.associate { it.apiValue to null }).mapNotNull { choice ->
        // A type AdGuard adds later has no name here, and the log can't be asked for it.
        AdGuardLogContent.fromApi(choice.id)?.let { ChoiceRow(choice.id, stringResource(it.label()), choice.requests) }
    }
    AdGuardLogFilterKind.Categories -> AdGuardParentalCategory.entries.map { ChoiceRow(it.apiValue, stringResource(it.label()), null) }
}

private fun AdGuardLogFilter.chosenIds(kind: AdGuardLogFilterKind, currentServer: String): Set<String> = when (kind) {
    AdGuardLogFilterKind.Period -> emptySet()
    AdGuardLogFilterKind.Servers -> servers.chosenIds(currentServer)
    AdGuardLogFilterKind.Devices -> devices.keys
    AdGuardLogFilterKind.Countries -> countries
    AdGuardLogFilterKind.Contents -> contents.mapTo(HashSet()) { it.apiValue }
    AdGuardLogFilterKind.Companies -> companies.keys
    AdGuardLogFilterKind.Categories -> categories.mapTo(HashSet()) { it.apiValue }
}

/** The page's first row, "All …": for servers that is a choice of its own, for the others the same as none. */
private fun AdGuardLogFilter.withAll(kind: AdGuardLogFilterKind): AdGuardLogFilter =
    if (kind == AdGuardLogFilterKind.Servers) withServers(AdGuardLogServers.All) else without(kind)

private fun AdGuardLogFilter.toggled(
    kind: AdGuardLogFilterKind,
    id: String,
    label: String,
    currentServer: String,
    names: Map<String, String>,
): AdGuardLogFilter = when (kind) {
    AdGuardLogFilterKind.Period -> this
    AdGuardLogFilterKind.Servers -> withServers(servers.toggled(id, currentServer, names))
    AdGuardLogFilterKind.Devices -> copy(devices = devices.toggled(id, label))
    AdGuardLogFilterKind.Companies -> copy(companies = companies.toggled(id, label))
    AdGuardLogFilterKind.Countries -> copy(countries = countries.toggled(id))
    AdGuardLogFilterKind.Contents -> AdGuardLogContent.fromApi(id)?.let { copy(contents = contents.toggled(it)) } ?: this
    AdGuardLogFilterKind.Categories -> AdGuardParentalCategory.fromApi(id)?.let { copy(categories = categories.toggled(it)) } ?: this
}

private fun Map<String, String>.toggled(id: String, name: String): Map<String, String> = if (id in this) this - id else this + (id to name)

private fun <T> Set<T>.toggled(value: T): Set<T> = if (value in this) this - value else this + value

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
