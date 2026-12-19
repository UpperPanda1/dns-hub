package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.ConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistWork
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.catalogSections
import org.rafee_m.dnshub.viewmodel.adguard.unknownAdded

// Settings → Blocklists and its Manage page (screens design §7.7 as corrected 2026-12-18; plan
// 2026-12-18-adguard-blocklists, Task 5). The page lists the lists the server has, each with a switch (on/off);
// Manage shows AdGuard's catalog, each list with a checkbox (added). The controls follow the app's own conventions:
// a Switch is an on/off setting (as on Security), a Checkbox is "in my list" (as ADNS's NextDNS blocklists).

/** The server's page on the website, for what only the website can do (custom blocklists, AdGuard plan §0.11 J5). */
private fun websiteBlocklistsUrl(serverId: String) =
    "https://adguard-dns.io/en/dashboard/settings/blocklist?server_id=${Uri.encode(serverId)}"

/** One ViewModel for both pages (same key), so Manage's changes are on the page when the user goes back. */
@Composable
private fun blocklistsViewModel(): AdGuardBlocklistsViewModel =
    viewModel(key = AdGuardBlocklistsViewModel.KEY, factory = AdGuardBlocklistsViewModel.factory)

/** Shows the ViewModel's one-off message in the snackbar, then clears it. */
@Composable
private fun NoticeEffect(state: AdGuardBlocklistsUiState, viewModel: AdGuardBlocklistsViewModel, host: SnackbarHostState) {
    val text = state.notice?.let { noticeText(it) }
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        try {
            host.showSnackbar(text)
        } finally {
            viewModel.consumeNotice()
        }
    }
}

@Composable
fun AdGuardBlocklistsScreen(onBack: () -> Unit, onManage: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel = blocklistsViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel) { viewModel.open() }
    NoticeEffect(state, viewModel, snackbarHostState)

    AdGuardBlocklistsContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onMasterChange = viewModel::setMaster,
        onListChange = viewModel::setEnabled,
        onManage = onManage,
        onOpenWebsite = { state.account?.profileId?.let { uriHandler.openUri(websiteBlocklistsUrl(it)) } },
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun AdGuardBlocklistsContent(
    state: AdGuardBlocklistsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onMasterChange: (Boolean) -> Unit,
    onListChange: (String, Boolean) -> Unit,
    onManage: () -> Unit,
    onOpenWebsite: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_blocklists_title),
        description = serverLine(state),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(state.loading, state.error, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (state.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (state.loaded) blocklistsItems(state, onMasterChange, onListChange, onManage, onOpenWebsite)
    }
}

private fun LazyListScope.blocklistsItems(
    state: AdGuardBlocklistsUiState,
    onMasterChange: (Boolean) -> Unit,
    onListChange: (String, Boolean) -> Unit,
    onManage: () -> Unit,
    onOpenWebsite: () -> Unit,
) {
    val idle = state.saving == null
    val master = state.masterEnabled
    item(key = "master") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.adguard_blocklists_title),
                description = stringResource(R.string.adguard_blocklists_description),
                checked = master == true,
                enabled = idle && master != null,
                saving = state.saving == AdGuardBlocklistWork.Master,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = onMasterChange,
            )
        }
    }
    // The website keeps the lists changeable while blocklists are off (J3); the hint says why nothing is filtered.
    if (master == false) {
        item(key = "off-hint") { AdGuardNoticeCard(stringResource(R.string.adguard_blocklists_off_hint), Icons.Filled.Info) }
    }
    item(key = "summary") {
        val format = remember { NumberFormat.getIntegerInstance() }
        val summary = state.summary
        Text(
            text = stringResource(R.string.adguard_blocklists_rules, format.format(summary.enabledRules)) + " · " +
                stringResource(R.string.adguard_blocklists_count, format.format(summary.enabledLists)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
        )
    }
    item(key = "manage") {
        Column(Modifier.padding(bottom = 12.dp)) {
            NavigationSettingRow(
                title = stringResource(R.string.adguard_blocklists_manage),
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                onClick = onManage,
            )
        }
    }
    val added = state.added
    if (added.isEmpty()) {
        item(key = "none") { AdGuardNoticeCard(stringResource(R.string.adguard_blocklists_none), Icons.Filled.FilterList) }
    }
    itemsIndexed(added, key = { _, row -> "list-${row.id}" }) { index, row ->
        Column(Modifier.padding(bottom = if (index == added.lastIndex) 0.dp else 4.dp)) {
            ToggleSettingRow(
                title = row.list?.name ?: stringResource(R.string.adguard_blocklists_unknown),
                description = row.list?.let { blocklistDetails(it) } ?: row.id,
                checked = row.enabled,
                position = segmentPosition(index, added.size),
                enabled = idle,
                saving = state.saving == AdGuardBlocklistWork.Entry(row.id),
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = { onListChange(row.id, it) },
            )
        }
    }
    item(key = "custom") {
        Column(Modifier.padding(top = 20.dp, bottom = 24.dp)) {
            NavigationSettingRow(
                title = stringResource(R.string.adguard_blocklists_custom),
                description = stringResource(R.string.adguard_blocklists_custom_description),
                trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
                onClick = onOpenWebsite,
            )
        }
    }
}

@Composable
fun AdGuardBlocklistCatalogScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel = blocklistsViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    // The search text is no secret, so it may survive rotation and process death (CLAUDE.md §9).
    var query by rememberSaveable { mutableStateOf("") }
    var askFirst by remember { mutableStateOf<AdGuardBlocklist?>(null) }
    LaunchedEffect(viewModel) { viewModel.open() }
    NoticeEffect(state, viewModel, snackbarHostState)

    askFirst?.let { list ->
        ConfirmationDialog(
            title = stringResource(R.string.adguard_blocklists_problematic_title),
            body = stringResource(R.string.adguard_blocklists_problematic_body),
            confirmLabel = stringResource(R.string.adguard_blocklists_problematic_confirm),
            onConfirm = {
                askFirst = null
                viewModel.add(list.id)
            },
            onDismiss = { askFirst = null },
        )
    }

    AdGuardBlocklistCatalogContent(
        state = state,
        query = query,
        onQueryChange = { query = it },
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        // Lists AdGuard tags "problematic" ask first, as the website does (J2).
        onAdd = { list -> if (list.problematic) askFirst = list else viewModel.add(list.id) },
        onRemove = viewModel::remove,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun AdGuardBlocklistCatalogContent(
    state: AdGuardBlocklistsUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onAdd: (AdGuardBlocklist) -> Unit,
    onRemove: (String) -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    // Derived once per change of the inputs, not on every recomposition (no work in composition, CLAUDE.md §9).
    val sections = remember(state.catalog, state.entries, query) { catalogSections(state.catalog, state.entries, query) }
    val unknown = remember(state.catalog, state.entries) { unknownAdded(state.catalog, state.entries) }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_blocklists_manage),
        description = serverLine(state),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(state.loading, state.error, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (state.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (!state.loaded) return@SettingsScreenScaffold
        val idle = state.saving == null
        item(key = "search") { SearchField(query, onQueryChange) }
        sections.forEach { (category, rows) ->
            item(key = "header-${category.name}") { CategoryHeader(category) }
            itemsIndexed(rows, key = { _, row -> "row-${row.list.id}" }) { index, row ->
                CatalogRowItem(
                    title = row.list.name,
                    description = row.list.description,
                    details = blocklistDetails(row.list),
                    added = row.added,
                    enabled = idle,
                    position = segmentPosition(index, rows.size),
                    last = index == rows.lastIndex,
                    onChange = { add -> if (add) onAdd(row.list) else onRemove(row.list.id) },
                )
            }
        }
        // Lists the server has that AdGuard's catalog doesn't know any more (J6): removable here, shown always.
        if (unknown.isNotEmpty() && query.isBlank()) {
            item(key = "header-unknown") { SectionLabel(stringResource(R.string.adguard_blocklists_unknown_section)) }
            itemsIndexed(unknown, key = { _, entry -> "unknown-${entry.id}" }) { index, entry ->
                CatalogRowItem(
                    title = stringResource(R.string.adguard_blocklists_unknown),
                    description = entry.id,
                    details = null,
                    added = true,
                    enabled = idle,
                    position = segmentPosition(index, unknown.size),
                    last = index == unknown.lastIndex,
                    onChange = { add -> if (!add) onRemove(entry.id) },
                )
            }
        }
        if (sections.isEmpty() && query.isNotBlank()) {
            item(key = "nothing") {
                AdGuardNoticeCard(stringResource(R.string.adguard_blocklists_nothing_found), Icons.Filled.SearchOff)
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    // Styled as the NextDNS list screens' search (GenericListScreen).
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search)) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}

@Composable
private fun SectionLabel(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.settingsLabel,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp),
)

@Composable
private fun CategoryHeader(category: AdGuardBlocklistCategory) {
    val (title, description) = when (category) {
        AdGuardBlocklistCategory.General ->
            R.string.adguard_blocklists_category_general to R.string.adguard_blocklists_general_description
        AdGuardBlocklistCategory.Security ->
            R.string.adguard_blocklists_category_security to R.string.adguard_blocklists_security_description
        AdGuardBlocklistCategory.Regional ->
            R.string.adguard_blocklists_category_regional to R.string.adguard_blocklists_regional_description
        AdGuardBlocklistCategory.Other ->
            R.string.adguard_blocklists_category_other to R.string.adguard_blocklists_other_description
    }
    Column {
        SectionLabel(stringResource(title))
        Text(
            text = stringResource(description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
    }
}

/** A catalog row: tapping the row or the checkbox adds or removes the list. */
@Composable
private fun CatalogRowItem(
    title: String,
    description: String?,
    details: String?,
    added: Boolean,
    enabled: Boolean,
    position: org.rafee_m.dnshub.ui.components.SegmentPosition,
    last: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Column(Modifier.padding(bottom = if (last) 0.dp else 4.dp)) {
        ResourceSettingRow(
            title = title,
            description = description,
            position = position,
            enabled = enabled,
            selected = added,
            trailing = { Checkbox(checked = added, enabled = enabled, onCheckedChange = onChange) },
            supporting = details?.let { text ->
                {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            alignment = Alignment.CenterVertically,
            onClick = { if (enabled) onChange(!added) },
        )
    }
}

/** "207,344 rules · Updated 2 hours ago", from what AdGuard said; `null` when it said neither. */
@Composable
private fun blocklistDetails(list: AdGuardBlocklist): String? {
    val format = remember { NumberFormat.getIntegerInstance() }
    return listOfNotNull(
        list.rulesCount?.let { count ->
            pluralStringResource(
                R.plurals.adguard_blocklist_rules,
                count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                format.format(count),
            )
        },
        list.updatedAtMillis?.let { stringResource(R.string.adguard_blocklist_updated, relativeTime(it)) },
    ).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun serverLine(state: AdGuardBlocklistsUiState): String =
    state.serverName?.let { stringResource(R.string.adguard_devices_server, it) } ?: stringResource(R.string.adguard_no_server)

@Composable
private fun noticeText(notice: AdGuardBlocklistsNotice): String = stringResource(
    when (notice) {
        AdGuardBlocklistsNotice.ChangedElsewhere -> R.string.adguard_blocklists_changed_elsewhere
        is AdGuardBlocklistsNotice.Failed -> when (notice.error) {
            AdGuardSettingWriteError.Offline -> R.string.network_error_please_try_again
            AdGuardSettingWriteError.NotAllowed -> R.string.adguard_settings_error_not_allowed
            AdGuardSettingWriteError.Gone -> R.string.adguard_settings_error_gone
            AdGuardSettingWriteError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
            AdGuardSettingWriteError.Unknown -> R.string.unknown_error
        }
    },
)

// --- Previews (not seen on a phone; plan Task 5) ---

private val previewCatalog = listOf(
    AdGuardBlocklist(
        "adguard_dns_filter", "AdGuard DNS filter", "Ads and trackers, simplified for DNS-level blocking", 207_344,
        System.currentTimeMillis() - 7_200_000L, AdGuardBlocklistCategory.General,
    ),
    AdGuardBlocklist("adguard_popup_filter", "AdGuard DNS Popup Hosts filter", "Pop-up windows", 1_032, null, AdGuardBlocklistCategory.General),
    AdGuardBlocklist("hagezi_ultimate", "HaGeZi's Ultimate Blocklist", "Strict", 300_000, null, AdGuardBlocklistCategory.General, problematic = true),
    AdGuardBlocklist("phishing_army", "Phishing Army", "Phishing domains", 150_000, null, AdGuardBlocklistCategory.Security),
    AdGuardBlocklist("pl_filter", "Polish filter", "Polish sites", 12_000, null, AdGuardBlocklistCategory.Regional),
)

private val previewState = AdGuardBlocklistsUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
    masterEnabled = true,
    entries = listOf(
        AdGuardListEntry("adguard_dns_filter", true),
        AdGuardListEntry("phishing_army", false),
        AdGuardListEntry("retired_list", true),
    ),
    catalog = previewCatalog,
    loaded = true,
)

@Composable
private fun PreviewPage(state: AdGuardBlocklistsUiState) = AdnsTheme {
    AdGuardBlocklistsContent(state, {}, {}, {}, {}, { _, _ -> }, {}, {})
}

@Composable
private fun PreviewCatalog(state: AdGuardBlocklistsUiState, query: String = "") = AdnsTheme {
    AdGuardBlocklistCatalogContent(state, query, {}, {}, {}, {}, {}, {})
}

@Preview(name = "AdGuard blocklists · light", showBackground = true, heightDp = 1100)
@Preview(name = "AdGuard blocklists · dark", showBackground = true, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsPreview() = PreviewPage(previewState)

@Preview(name = "AdGuard blocklists · off · light", showBackground = true, heightDp = 1100)
@Preview(name = "AdGuard blocklists · off · dark", showBackground = true, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsOffPreview() = PreviewPage(previewState.copy(masterEnabled = false))

@Preview(name = "AdGuard blocklists · saving · light", showBackground = true, heightDp = 1100)
@Preview(name = "AdGuard blocklists · saving · dark", showBackground = true, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsSavingPreview() =
    PreviewPage(previewState.copy(saving = AdGuardBlocklistWork.Entry("phishing_army")))

@Preview(name = "AdGuard blocklists · empty · light", showBackground = true)
@Preview(name = "AdGuard blocklists · empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsEmptyPreview() = PreviewPage(previewState.copy(entries = emptyList()))

@Preview(name = "AdGuard blocklists · offline · light", showBackground = true)
@Preview(name = "AdGuard blocklists · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsOfflinePreview() =
    PreviewPage(AdGuardBlocklistsUiState(account = previewState.account, error = AdGuardLoadError.Offline))

@Preview(name = "AdGuard manage blocklists · light", showBackground = true, heightDp = 1400)
@Preview(name = "AdGuard manage blocklists · dark", showBackground = true, heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistCatalogPreview() = PreviewCatalog(previewState)

@Preview(name = "AdGuard manage blocklists · nothing found · light", showBackground = true)
@Preview(name = "AdGuard manage blocklists · nothing found · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistCatalogNothingFoundPreview() = PreviewCatalog(previewState, query = "zzz")
