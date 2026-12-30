package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import android.icu.text.NumberFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanyTypes
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsContent
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import org.rafee_m.dnshub.domain.adguard.percentOf
import org.rafee_m.dnshub.ui.components.StatCardShell
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsList
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsListState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsPage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsUiState

/** What the pages can do beyond the tab's [AdGuardStatsActions]. [onPick]: the row, and whether only its blocked requests. */
internal class AdGuardStatsPageActions(
    val onBack: () -> Unit,
    val onSort: (AdGuardCompanySort) -> Unit,
    val onPick: (AdGuardStatsPick, Boolean) -> Unit,
)

/**
 * The website's Companies and Traffic destination pages, on top of the Stats tab (plan 2026-12-24-adguard-companies-destinations, Task 4).
 * A row opens a sheet with its numbers and the ways to Logs ([AdGuardStatsRowSheet]).
 */
@Composable
internal fun AdGuardStatsPageScreen(
    page: AdGuardStatsPage,
    state: AdGuardStatsUiState,
    actions: AdGuardStatsActions,
    pageActions: AdGuardStatsPageActions,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: LazyListState = rememberLazyListState(),
) {
    val rows = remember(state.list.list) { state.list.list?.let(::pageRows).orEmpty() }
    // The row's key, not the row: a String can be saved over a rotation, and a row that is gone after a refresh closes its sheet.
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val total = remember(rows) { rows.sumOf { it.requests } }
    val country = (page as? AdGuardStatsPage.Companies)?.country
    SettingsScreenScaffold(
        onBack = pageActions.onBack,
        title = stringResource(if (page is AdGuardStatsPage.Companies) R.string.adguard_stats_companies_page else R.string.adguard_stats_destinations_page),
        description = listOfNotNull(country?.let { stringResource(R.string.adguard_stats_destination, logCountry(it)) }, statsServer(state)).joinToString("\n"),
        refreshing = state.list.refreshing,
        onRefresh = actions.onRefresh,
        innerPadding = innerPadding,
        scrollState = scrollState,
    ) {
        item(key = "filter") {
            if (country == null) {
                StatsFilterBar(state, actions, outdated = state.list.outdated)
            } else {
                // The heading names the country that counts here; the tab's own countries would only confuse, and stay as they are.
                StatsFilterBar(
                    state = state.copy(filter = state.filter.copy(countries = emptySet())),
                    actions = actions.keepingCountries(state.filter.countries),
                    outdated = state.list.outdated,
                    filterButton = false,
                )
            }
        }
        countingItem(state, actions)
        adGuardLoadStateItems(
            loading = state.list.loading && rows.isEmpty(),
            error = state.list.error,
            onRetry = actions.onRefresh,
            onSignInAgain = actions.onSignInAgain,
        )
        state.listEmpty?.let { why -> item(key = "empty") { EmptyNotice(why, state.spans.last(), actions) } }
        if (rows.isNotEmpty()) pageItems(state, rows, total, pageActions.onSort) { openKey = it }
    }
    rows.firstOrNull { it.key == openKey }?.let { row ->
        AdGuardStatsRowSheet(
            row = row,
            website = state.website,
            onPick = { pick, onlyBlocked ->
                // The sheet is a window of its own: left open, it would hang over the Logs tab while that slides in.
                openKey = null
                pageActions.onPick(pick, onlyBlocked)
            },
            onCompanies = { code ->
                openKey = null
                actions.onPage(AdGuardStatsPage.Companies(code))
            },
            onDismiss = { openKey = null },
        )
    }
}

private fun AdGuardStatsActions.keepingCountries(countries: Set<String>) = AdGuardStatsActions(
    onSpan, onOpenFilters, { onFilter(it.copy(countries = countries)) }, onRefresh, onSignInAgain, onPick, onPage, onOpenAccount,
)

private fun LazyListScope.pageItems(
    state: AdGuardStatsUiState,
    rows: List<StatsPageRow>,
    total: Long,
    onSort: (AdGuardCompanySort) -> Unit,
    onOpen: (String) -> Unit,
) {
    val list = state.list.list ?: return
    // Rows of the question before are dimmed and lead nowhere, as on the tab.
    val outdated = state.list.outdated
    val alpha = if (outdated) 0.5f else 1f
    list.sinceMillis?.let { since -> item(key = "since") { SinceText(state.span, since) } }
    if (list is AdGuardStatsList.Companies) {
        val byRequests = state.companySort == AdGuardCompanySort.Requests
        (if (byRequests) list.companies.topRequested else list.companies.topBlocked)?.let { top ->
            item(key = "top") {
                Box(Modifier.padding(bottom = 16.dp).alpha(alpha)) {
                    TopCompanyCard(if (byRequests) R.string.adguard_stats_top_requested_company else R.string.adguard_stats_top_blocked_company, top)
                }
            }
        }
        item(key = "sort") {
            StatsMenu(AdGuardCompanySort.entries, state.companySort, { it.label() }, onSort, Modifier.padding(bottom = 12.dp))
        }
    }
    itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, _ -> "row" }) { index, row ->
        val number = remember { NumberFormat.getIntegerInstance() }
        Box(Modifier.padding(bottom = 4.dp).alpha(alpha)) {
            StatsRow(
                row = row.asCardRow(),
                value = number.format(row.requests),
                position = segmentPosition(index, rows.size),
                onClick = if (outdated) null else ({ onOpen(row.key) }),
                share = if (row is StatsPageRow.Destination) percentOf(row.requests, total) else null,
            )
        }
    }
    if (!list.complete) {
        item(key = "cut") { Box(Modifier.padding(top = 12.dp)) { AdGuardNoticeCard(stringResource(R.string.adguard_stats_list_cut), Icons.Filled.Info) } }
    }
}

/** "Last hour" of the official API begins at a full hour; without this line the numbers seem not to fit the tab's. */
@Composable
private fun SinceText(span: AdGuardStatsSpan, since: Long) = Text(
    text = stringResource(R.string.adguard_stats_requests_since, statsPointLabel(span, since, LocalConfiguration.current.locales[0])),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(bottom = 12.dp),
)

@StringRes
private fun AdGuardCompanySort.label(): Int = when (this) {
    AdGuardCompanySort.Requests -> R.string.adguard_stats_sort_requested
    AdGuardCompanySort.Blocked -> R.string.adguard_stats_sort_blocked
}

/** What kind of requests the first company of the chosen order got. */
@Composable
private fun TopCompanyCard(@StringRes title: Int, top: AdGuardCompanyTypes) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val all = top.contents.sumOf { it.requests }
    StatCardShell(title = stringResource(title), description = null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            val name = companyName(top.id, top.name)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StatsBadge(name)
                Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            top.contents.filter { it.requests > 0 }.forEach { type ->
                // With a large font the number goes to a line of its own instead of cutting the word.
                FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = stringResource(type.content.label()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${number.format(type.requests)} · ${stringResource(R.string.adguard_stats_share, percentOf(type.requests, all))}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

// --- rows ---

/** A row of either page. [key] is its own even if two rows look the same. */
internal sealed interface StatsPageRow {
    val key: String
    val requests: Long

    data class Company(override val key: String, val company: AdGuardCompany) : StatsPageRow {
        override val requests get() = company.requests

        /** [key] holds the site (CLAUDE.md §11). */
        override fun toString(): String = "Company(****)"
    }

    data class Destination(override val key: String, val code: String, val row: AdGuardStatsRow) : StatsPageRow {
        override val requests get() = row.requests
    }
}

/**
 * A lazy list crashes on two equal keys, and two companies can look the same: with an API key a name is worked out from a domain. So a
 * repeated key gets a number.
 */
internal fun pageRows(list: AdGuardStatsList): List<StatsPageRow> {
    val seen = mutableMapOf<String, Int>()
    fun unique(key: String): String {
        val before = seen.merge(key, 1, Int::plus) ?: 1
        return if (before == 1) key else "$key #$before"
    }
    return when (list) {
        is AdGuardStatsList.Companies -> list.companies.rows.map { StatsPageRow.Company(unique("company ${it.id} ${it.name} ${it.topDomain}"), it) }
        is AdGuardStatsList.Destinations -> list.destinations.rows.mapNotNull { row ->
            row.id?.let { code -> StatsPageRow.Destination(unique("country $code"), code, row) }
        }
    }
}

@Composable
internal fun companyName(id: String?, name: String?): String = name ?: id ?: stringResource(R.string.adguard_stats_unknown_company)

@Composable
private fun StatsPageRow.asCardRow(): StatsCardRow = when (this) {
    is StatsPageRow.Company -> {
        val number = remember { NumberFormat.getIntegerInstance() }
        val name = companyName(company.id, company.name)
        val domains = pluralStringResource(
            R.plurals.adguard_stats_domains_count, company.domains.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), number.format(company.domains),
        )
        StatsCardRow(key, name, requests, "$domains · ${blockedText(company.blocked, requests)}", leading = { StatsBadge(name) })
    }
    is StatsPageRow.Destination -> StatsCardRow(
        key, logCountry(code), requests, blockedText(row.blocked, requests), leading = { DestinationBadge(code) },
    )
}

// --- Previews (not seen on a phone) ---

internal val previewCompanies = AdGuardCompanies(
    rows = listOf(
        AdGuardCompany("google", "Google", 5877, 434, 246, "accounts.example.com", "ads.example.com"),
        AdGuardCompany("meta", "Meta Platforms, Inc.", 2048, 1, 53, "static.example.net", "log.example.net"),
        AdGuardCompany("signal.example", null, 88, 0, 2, "chat.signal.example", null),
        AdGuardCompany("long", "A company with a very long name that needs more than one line", 12, 12, 1, "a-very-long-subdomain.with-many-parts.example.org", null),
        AdGuardCompany(null, null, 1, 0, 1, null, null),
    ),
    topRequested = AdGuardCompanyTypes(
        "google", "Google",
        listOf(1869L, 27L, 0L, 1987L, 1978L).mapIndexed { i, count -> AdGuardStatsContent(AdGuardLogContent.entries[i], count) },
    ),
)

internal val previewDestinations = AdGuardDestinations(
    listOf(
        AdGuardStatsRow("US", null, 6540, 206), AdGuardStatsRow("QN", null, 4395, 63), AdGuardStatsRow("SG", null, 3613, 67),
        AdGuardStatsRow(UNKNOWN_COUNTRY, null, 1925, 29), AdGuardStatsRow("DE", null, 59, 0),
    ),
)

private val previewCompaniesState = previewStatsState.copy(
    page = AdGuardStatsPage.Companies(),
    list = AdGuardStatsListState(AdGuardStatsList.Companies(previewCompanies)),
)
private val previewDestinationsState = previewStatsState.copy(
    page = AdGuardStatsPage.Destinations,
    list = AdGuardStatsListState(AdGuardStatsList.Destinations(previewDestinations)),
)

@Composable
private fun PreviewPage(state: AdGuardStatsUiState) = AdnsTheme {
    AdGuardStatsPageScreen(
        page = requireNotNull(state.page),
        state = state,
        actions = AdGuardStatsActions({}, {}, {}, {}, {}, {}),
        pageActions = AdGuardStatsPageActions({}, {}, { _, _ -> }),
    )
}

@Preview(name = "AdGuard companies · light", heightDp = 1200)
@Preview(name = "AdGuard companies · dark", heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCompaniesPreview() = PreviewPage(previewCompaniesState)

@Preview(name = "AdGuard companies · one destination, API key, cut", heightDp = 1200)
@Composable
private fun AdGuardCompaniesOfCountryPreview() = PreviewPage(
    previewCompaniesState.copy(
        account = previewCompaniesState.account?.copy(hasAdGuardWebApi = false),
        page = AdGuardStatsPage.Companies("DE"),
        filter = AdGuardLogFilter(devices = mapOf("d1" to "Pixel 9"), countries = setOf("US")),
        span = AdGuardStatsSpan.Hour1,
        list = AdGuardStatsListState(
            AdGuardStatsList.Companies(previewCompanies.copy(topRequested = null, complete = false, sinceMillis = 1_798_120_800_000)),
        ),
    ),
)

@Preview(name = "AdGuard destinations · light", heightDp = 1000)
@Preview(name = "AdGuard destinations · dark", heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDestinationsPreview() = PreviewPage(previewDestinationsState)

@Preview(name = "AdGuard destinations · another period on its way")
@Composable
private fun AdGuardDestinationsOutdatedPreview() = PreviewPage(
    previewDestinationsState.copy(list = previewDestinationsState.list.copy(outdated = true, loading = true)),
)

@Preview(name = "AdGuard companies · nothing in 24 hours")
@Composable
private fun AdGuardCompaniesEmptyPreview() = PreviewPage(
    previewCompaniesState.copy(list = AdGuardStatsListState(AdGuardStatsList.Companies(AdGuardCompanies(emptyList())))),
)

@Preview(name = "AdGuard companies · offline")
@Composable
private fun AdGuardCompaniesOfflinePreview() = PreviewPage(previewCompaniesState.copy(list = AdGuardStatsListState(error = AdGuardLoadError.Offline)))

@Preview(name = "AdGuard companies · 200 % font", heightDp = 2400, fontScale = 2f)
@Composable
private fun AdGuardCompaniesLargeFontPreview() = PreviewPage(previewCompaniesState)

@Preview(name = "AdGuard destinations · 200 % font", heightDp = 1800, fontScale = 2f)
@Composable
private fun AdGuardDestinationsLargeFontPreview() = PreviewPage(previewDestinationsState)
