package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.logs.withChosen
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.chosenIds
import org.rafee_m.dnshub.domain.adguard.toggled
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogChoiceKind
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogChoices

// One page of a filter sheet: a list to tick (servers, devices, countries …), shared by the sheets of Logs and Stats, and the
// pieces both sheets are made of (plans 2026-12-23-adguard-log-filters, Task 4, and -stats, Task 2).

/** One choice as a page shows it: [label] is what the page's search looks through. */
private data class ChoiceRow(val id: String, val label: String, val requests: Long?)

/** Longer lists get a search field. */
private const val SEARCH_FROM = 12

/**
 * What can be chosen for one kind of filter, with the search field for long lists. It changes [draft] and knows nothing else of
 * the tab it is used in.
 *
 * @param currentServer the server being configured.
 * @param onLoadChoices called when the page needs a list that isn't in [choices]; the ViewModel asks only if it is missing.
 */
@Composable
internal fun AdGuardFilterChoicePage(
    kind: AdGuardLogFilterKind,
    draft: AdGuardLogFilter,
    currentServer: String,
    choices: Map<AdGuardLogChoiceKind, AdGuardLogChoices>,
    onDraft: (AdGuardLogFilter) -> Unit,
    onLoadChoices: (AdGuardLogChoiceKind) -> Unit,
    onBack: () -> Unit,
) {
    val source = kind.choices()
    // Also when other servers dropped the choices, or after Back and again: the ViewModel asks only if they are missing.
    LaunchedEffect(source, draft.servers) { source?.let(onLoadChoices) }
    val read = if (source == null) AdGuardLogChoices.Ready(emptyList()) else choices[source] ?: AdGuardLogChoices.Loading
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
                    onAction = { source?.let(onLoadChoices) },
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
                onAll = { onDraft(draft.withAll(kind)) },
                onToggle = { row -> onDraft(draft.toggled(kind, row.id, row.label, currentServer, rows.associate { it.id to it.label })) },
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

// --- pieces ---

@Composable
internal fun SheetList(content: LazyListScope.() -> Unit) =
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), content = content)

@Composable
internal fun SheetTitle(text: String, modifier: Modifier = Modifier) = Text(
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
internal fun Modifier.unavailable(unavailable: Boolean): Modifier =
    if (unavailable) alpha(0.6f).semantics(mergeDescendants = true) { disabled() } else this

@Composable
internal fun SheetChevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)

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
