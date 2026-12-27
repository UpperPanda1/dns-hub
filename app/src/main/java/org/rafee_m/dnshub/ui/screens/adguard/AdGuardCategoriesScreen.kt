package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardCategoryRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.filterCategoryRows
import org.rafee_m.dnshub.viewmodel.adguard.parentalCategoryRows

/**
 * Settings → Parental control → Block websites by category, for a sign-in with e-mail and password (plan
 * 2026-12-27-adguard-parental-categories, Task 2). Built like its sibling, Block popular services, without the badges: the website has no
 * icons here either.
 *
 * @param scrollTo a category to show at once, when a request in the log led here; [onScrolled] once it is on screen.
 */
@Composable
fun AdGuardCategoriesScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit, scrollTo: String? = null, onScrolled: () -> Unit = {}) {
    val viewModel = parentalViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(viewModel) { viewModel.open() }
    ParentalNoticeEffect(state, viewModel, snackbarHostState)
    ParentalQuestion(state, viewModel)

    AdGuardCategoriesContent(
        state = state,
        query = query,
        onQueryChange = { query = it },
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onEnable = viewModel::enable,
        onChange = viewModel::setCategoryBlocked,
        onOpenWebsite = {
            state.page.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("parental/categories", it)) }
        },
        snackbarHostState = snackbarHostState,
        scrollTo = scrollTo,
        onScrolled = onScrolled,
    )
}

@Composable
fun AdGuardCategoriesContent(
    state: AdGuardParentalUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onEnable: () -> Unit,
    onChange: (String, Boolean) -> Unit,
    onOpenWebsite: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    scrollTo: String? = null,
    onScrolled: () -> Unit = {},
) {
    val page = state.page
    // The search looks at the names shown, which only the screen knows.
    val names = AdGuardParentalCategory.entries.associate { it.apiValue to stringResource(it.label()) }
    val rows = remember(state.categories, query, names) {
        state.categories?.let { all -> filterCategoryRows(all, query) { names[it.id].orEmpty() } }
    }
    val scroll = rememberLazyListState()
    // Used once: kept, it would scroll again whenever the row moves, for instance while the user types in the search.
    var pending by rememberSaveable { mutableStateOf(scrollTo) }
    val target = pending?.let { id -> rows?.indexOfFirst { it.id == id } }
    // Once the rows are there. A list has no "scroll to this key", so the items
    // above the rows are counted: title, server, the spinner, an error, the notice while Parental control is off, the search.
    val above = 3 + listOf(page.loading, page.error != null, state.enabled == false).count { it }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (target >= 0) scroll.scrollToItem(above + target)
        pending = null
        onScrolled()
    }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_parental_categories),
        description = parentalServerLine(page),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
        scrollState = scroll,
    ) {
        adGuardLoadStateItems(page, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (!page.loaded) return@SettingsScreenScaffold
        parentalOffNotice(state, onEnable)
        if (rows == null) {
            // Everything else could be read: AdGuard's website still has them, should it ever change the call this page depends on.
            item(key = "unknown") {
                AdGuardNoticeCard(
                    text = stringResource(R.string.adguard_parental_categories_unknown),
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    actionLabel = stringResource(R.string.adguard_pause_open_website),
                    onAction = onOpenWebsite,
                )
            }
            return@SettingsScreenScaffold
        }
        item(key = "search") { AdGuardSearchField(query, onQueryChange) }
        itemsIndexed(rows, key = { _, row -> "category-${row.id}" }) { index, row ->
            Column(Modifier.padding(bottom = if (index == rows.lastIndex) 0.dp else 4.dp)) {
                ToggleSettingRow(
                    title = names[row.id] ?: row.id,
                    description = if (row.category == AdGuardParentalCategory.Software) stringResource(R.string.adguard_parental_software_note) else null,
                    checked = row.blocked,
                    position = segmentPosition(index, rows.size),
                    enabled = !state.busy,
                    saving = state.isSaving(row.id),
                    toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                    onCheckedChange = { onChange(row.id, it) },
                )
            }
        }
        if (rows.isEmpty()) {
            item(key = "nothing") {
                AdGuardNoticeCard(stringResource(R.string.adguard_blocklists_nothing_found), Icons.Filled.SearchOff)
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

// --- Previews (not seen on a phone) ---

private val previewRows: List<AdGuardCategoryRow> =
    parentalCategoryRows(AdGuardParentalCategory.entries.map { AdGuardListEntry(it.apiValue, it.ordinal % 5 == 0) } + AdGuardListEntry("quantum", false))

private fun previewState(enabled: Boolean = true, categories: List<AdGuardCategoryRow>? = previewRows) = AdGuardParentalUiState(
    page = AdGuardSettingsPageUiState(
        account = previewParentalAccount.copy(hasAdGuardWebApi = true),
        values = mapOf(AdGuardSettingRegistry.parentalEnabled.id to enabled),
        loaded = true,
    ),
    categories = categories,
)

@Composable
private fun PreviewCategories(state: AdGuardParentalUiState, query: String = "") = AdnsTheme {
    AdGuardCategoriesContent(state, query, {}, {}, {}, {}, {}, { _, _ -> }, {})
}

@Preview(name = "AdGuard categories · light", showBackground = true, heightDp = 2200)
@Preview(name = "AdGuard categories · dark", showBackground = true, heightDp = 2200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCategoriesPreview() = PreviewCategories(previewState())

@Preview(name = "AdGuard categories · off · light", showBackground = true)
@Preview(name = "AdGuard categories · off · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCategoriesOffPreview() = PreviewCategories(previewState(enabled = false))

@Preview(name = "AdGuard categories · couldn't be read · light", showBackground = true)
@Preview(name = "AdGuard categories · couldn't be read · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCategoriesUnknownPreview() = PreviewCategories(previewState(categories = null))

@Preview(name = "AdGuard categories · nothing found", showBackground = true)
@Composable
private fun AdGuardCategoriesNothingFoundPreview() = PreviewCategories(previewState(), query = "zzz")

@Preview(name = "AdGuard categories · 200% font", showBackground = true, widthDp = 320, heightDp = 1400, fontScale = 2f)
@Composable
private fun AdGuardCategoriesLargeFontPreview() = PreviewCategories(previewState(), query = "so")
