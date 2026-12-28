package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.ConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AddedBlocklist
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistWork
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardCustomListMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice
import org.rafee_m.dnshub.viewmodel.adguard.catalogSections
import org.rafee_m.dnshub.viewmodel.adguard.unknownAdded

// Settings → Blocklists and its Manage page (screens design §7.7 as corrected 2026-12-18; plan
// 2026-12-18-adguard-blocklists, Task 5). The page lists the lists the server has, each with a switch (on/off);
// Manage shows AdGuard's catalog, each list with a checkbox (added). The controls follow the app's own conventions:
// a Switch is an on/off setting (as on Security), a Checkbox is "in my list" (as ADNS's NextDNS blocklists).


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
    val own by viewModel.own.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.open() }
    val context = LocalContext.current
    DisposableEffect(viewModel, context) {
        // The form may hold a password: it ends with the page, but not when Android only builds the page again, as after turning the phone.
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) viewModel.own.closeForm() }
    }
    LaunchedEffect(viewModel, state.checking) { if (state.checking) viewModel.followNewLists() }
    NoticeEffect(state, viewModel, snackbarHostState)
    CustomListMessageEffect(own.message, viewModel.own::consumeMessage, snackbarHostState)

    own.form?.let { form ->
        val lists = viewModel.own
        val actions = remember(lists) {
            AdGuardListFormActions(
                onName = lists::setName, onUrl = lists::setUrl, onDescription = lists::setDescription, onWithLogin = lists::setWithLogin,
                onUser = lists::setUser, onPassword = lists::setPassword, onPreview = lists::preview, onBack = lists::back, onAdd = lists::add,
                onClose = lists::closeForm,
            )
        }
        AdGuardCustomListDialog(form, state.usage, actions)
    }
    own.change?.let {
        val lists = viewModel.own
        AdGuardListChangeDialog(it, lists::setNewName, lists::setNewDescription, onSave = lists::saveChange, onDismiss = lists::closeChange)
    }
    own.removal?.let { AdGuardListRemovalDialog(it, onConfirm = viewModel.own::confirmRemove, onDismiss = viewModel.own::dismissRemove) }
    val showDetails = blocklistSheet(state, viewModel)
    state.asking?.let { AdGuardOwnListDialog(it.offer, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss) }

    AdGuardBlocklistsContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onMasterChange = viewModel::setMaster,
        onListChange = viewModel::setEnabled,
        onCustomChange = viewModel::setCustomEnabled,
        onAddCustom = viewModel.own::openForm,
        updating = own.updating,
        onUpdateCustom = viewModel.own::updateAll,
        onDetails = showDetails,
        onManage = onManage,
        onOpenWebsite = { state.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("blocklist", it)) } },
        snackbarHostState = snackbarHostState,
    )
}

/** The sheet with a list's details, for both pages; returns what opens it. Its *Edit* and *Remove* go on in a dialog, in its place. */
@Composable
private fun blocklistSheet(state: AdGuardBlocklistsUiState, viewModel: AdGuardBlocklistsViewModel): (String) -> Unit {
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val list = remember(shown, state.catalog) { state.catalog.firstOrNull { it.id == shown } }
    if (list != null) {
        AdGuardBlocklistSheet(
            list = list,
            canManage = list.custom && state.account?.hasAdGuardWebApi == true,
            onOpen = uriHandler::openUri,
            onChange = {
                shown = null
                viewModel.own.openChange(list)
            },
            onRemove = {
                shown = null
                viewModel.own.askRemove(list)
            },
            onDismiss = { shown = null },
        )
    }
    return { shown = it }
}

@Composable
fun AdGuardBlocklistsContent(
    state: AdGuardBlocklistsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onMasterChange: (Boolean) -> Unit,
    onListChange: (String, Boolean) -> Unit,
    onCustomChange: (String, Boolean) -> Unit,
    onAddCustom: () -> Unit,
    onUpdateCustom: () -> Unit,
    onDetails: (String) -> Unit,
    onManage: () -> Unit,
    onOpenWebsite: () -> Unit,
    updating: Boolean = false,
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
        if (state.loaded) {
            blocklistsItems(state, onMasterChange, onListChange, onDetails, onManage)
            customListsItems(state, updating, onCustomChange, onDetails, onAddCustom, onUpdateCustom, onOpenWebsite)
        }
    }
}

private fun LazyListScope.blocklistsItems(
    state: AdGuardBlocklistsUiState,
    onMasterChange: (Boolean) -> Unit,
    onListChange: (String, Boolean) -> Unit,
    onDetails: (String) -> Unit,
    onManage: () -> Unit,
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
    blocklistRows(added, state, onListChange, onDetails)
}

/**
 * The account's own lists, below AdGuard's as on the website: **all** of them, for a server has one only once it was switched on there. With
 * an API key they can be seen and switched; everything else needs the website's calls.
 */
private fun LazyListScope.customListsItems(
    state: AdGuardBlocklistsUiState,
    updating: Boolean,
    onCustomChange: (String, Boolean) -> Unit,
    onDetails: (String) -> Unit,
    onAdd: () -> Unit,
    onUpdate: () -> Unit,
    onOpenWebsite: () -> Unit,
) {
    val lists = state.custom
    item(key = "custom") {
        Column(Modifier.padding(top = 12.dp)) {
            SectionLabel(stringResource(R.string.adguard_blocklists_custom))
            CustomListsLimit(state)
        }
    }
    blocklistRows(lists, state, onCustomChange, onDetails)
    item(key = "custom-add") {
        val inApp = state.account?.hasAdGuardWebApi == true
        val canUpdate = inApp && lists.isNotEmpty()
        Column(Modifier.padding(top = if (lists.isEmpty()) 0.dp else 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ActionSettingRow(
                title = stringResource(R.string.adguard_blocklists_custom_add),
                description = if (inApp) null else stringResource(R.string.adguard_blocklists_custom_website),
                position = if (canUpdate) SegmentPosition.First else SegmentPosition.Single,
                leading = { Icon(Icons.Filled.Add, contentDescription = null) },
                trailing = {
                    Icon(if (inApp) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                },
                onClick = if (inApp) onAdd else onOpenWebsite,
            )
            if (canUpdate) {
                ActionSettingRow(
                    title = stringResource(if (updating) R.string.adguard_custom_list_updating else R.string.adguard_custom_list_update_all),
                    description = stringResource(R.string.adguard_custom_list_update_description),
                    position = SegmentPosition.Last,
                    enabled = !updating,
                    leading = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                    onClick = onUpdate,
                )
            }
        }
    }
}

/** "Rules: 5 of 100", and which lists don't fit into that. */
@Composable
private fun CustomListsLimit(state: AdGuardBlocklistsUiState) {
    val format = remember { NumberFormat.getIntegerInstance() }
    state.usage?.let { usage ->
        Text(
            text = stringResource(R.string.adguard_custom_list_limit, format.format(usage.used), format.format(usage.limit)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
        )
    }
    val idle = state.custom.mapNotNull { it.list }.filter { it.customState == AdGuardCustomListState.OverLimit }
    if (idle.isNotEmpty()) {
        AdGuardNoticeCard(stringResource(R.string.adguard_custom_list_limit_reached, idle.joinToString { it.name }), Icons.Filled.Warning, bottomSpace = 12.dp)
    }
}

/** What became of a change to the account's own lists. */
@Composable
private fun CustomListMessageEffect(message: AdGuardCustomListMessage?, onShown: () -> Unit, host: SnackbarHostState) {
    val text = when (message) {
        null -> null
        is AdGuardCustomListMessage.Added -> stringResource(R.string.adguard_custom_list_added, message.name)
        AdGuardCustomListMessage.Saved -> stringResource(R.string.adguard_device_saved)
        is AdGuardCustomListMessage.Removed -> stringResource(R.string.adguard_custom_list_removed, message.name)
        AdGuardCustomListMessage.Updating -> stringResource(R.string.adguard_custom_list_update_done)
        AdGuardCustomListMessage.UpdatedLately -> stringResource(R.string.adguard_custom_list_update_limit)
        AdGuardCustomListMessage.Gone -> stringResource(R.string.adguard_custom_list_gone)
        is AdGuardCustomListMessage.Failed -> stringResource(message.problem.text)
    }
    LaunchedEffect(message) {
        if (text == null) return@LaunchedEffect
        try {
            host.showSnackbar(text, duration = SnackbarDuration.Long)
        } finally {
            onShown()
        }
    }
}

/** Two places to tap, as in Settings: the switch, and the row for the details. A list AdGuard doesn't know any more has none. */
private fun LazyListScope.blocklistRows(
    rows: List<AddedBlocklist>,
    state: AdGuardBlocklistsUiState,
    onChange: (String, Boolean) -> Unit,
    onDetails: (String) -> Unit,
) =
    itemsIndexed(rows, key = { _, row -> "list-${row.id}" }) { index, row ->
        Column(Modifier.padding(bottom = if (index == rows.lastIndex) 0.dp else 4.dp)) {
            val name = row.list?.name ?: stringResource(R.string.adguard_blocklists_unknown)
            if (row.list == null) {
                ToggleSettingRow(
                    title = name,
                    description = row.id,
                    checked = row.enabled,
                    position = segmentPosition(index, rows.size),
                    enabled = state.saving == null,
                    toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                    onCheckedChange = { onChange(row.id, it) },
                )
            } else {
                ActionSettingRow(
                    title = name,
                    description = blocklistDetails(row.list),
                    position = segmentPosition(index, rows.size),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Switch(
                                checked = row.enabled,
                                enabled = state.saving == null,
                                onCheckedChange = { onChange(row.id, it) },
                                modifier = Modifier.semantics { contentDescription = name },
                            )
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    },
                    onClick = { onDetails(row.id) },
                )
            }
        }
    }

/** Why an own list does nothing, or may stop working; `null` when there is nothing to say. Each in AdGuard's words. */
private val AdGuardCustomListState.note: Int?
    @StringRes get() = when (this) {
        AdGuardCustomListState.Working -> null
        AdGuardCustomListState.Checking -> R.string.adguard_custom_list_checking
        AdGuardCustomListState.OverLimit -> R.string.adguard_custom_list_over_limit
        AdGuardCustomListState.Outdated -> R.string.adguard_custom_list_outdated
        AdGuardCustomListState.Broken -> R.string.adguard_custom_list_broken
        AdGuardCustomListState.TooLarge -> R.string.adguard_custom_list_too_large
        AdGuardCustomListState.Unknown -> R.string.adguard_custom_list_unknown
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
        onDetails = blocklistSheet(state, viewModel),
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
    onDetails: (String) -> Unit,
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
        item(key = "search") { AdGuardSearchField(query, onQueryChange) }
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
                    onDetails = { onDetails(row.list.id) },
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

/** A catalog row: tapping the row or the checkbox adds or removes the list; the "i" opens its details. */
@Composable
private fun CatalogRowItem(
    title: String,
    description: String?,
    details: String?,
    added: Boolean,
    enabled: Boolean,
    position: SegmentPosition,
    last: Boolean,
    onChange: (Boolean) -> Unit,
    onDetails: (() -> Unit)? = null,
) {
    Column(Modifier.padding(bottom = if (last) 0.dp else 4.dp)) {
        ResourceSettingRow(
            title = title,
            description = description,
            position = position,
            enabled = enabled,
            checked = added,
            checkedRole = Role.Checkbox,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onDetails != null) {
                        IconButton(onClick = onDetails) {
                            Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.adguard_blocklist_details, title))
                        }
                    }
                    Checkbox(checked = added, enabled = enabled, onCheckedChange = onChange)
                }
            },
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

/** "207,344 rules · Updated 2 hours ago", from what AdGuard said, and what keeps an own list from working; `null` when it said nothing. */
@Composable
internal fun blocklistDetails(list: AdGuardBlocklist): String? {
    val format = remember { NumberFormat.getIntegerInstance() }
    val facts = listOfNotNull(
        list.rulesCount?.let { count ->
            pluralStringResource(
                R.plurals.adguard_blocklist_rules,
                count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                format.format(count),
            )
        },
        list.updatedAtMillis?.let { stringResource(R.string.adguard_blocklist_updated, relativeTime(it)) },
    ).joinToString(" · ").ifEmpty { null }
    return listOfNotNull(facts, list.customState?.note?.let { stringResource(it) }).joinToString("\n").ifEmpty { null }
}

@Composable
private fun serverLine(state: AdGuardBlocklistsUiState): String =
    state.serverName?.let { stringResource(R.string.adguard_devices_server, it) } ?: stringResource(R.string.adguard_no_server)

/** Failures read as on every other server page; "changed elsewhere" uses the shared message. */
@Composable
private fun noticeText(notice: AdGuardBlocklistsNotice): String = when (notice) {
    AdGuardBlocklistsNotice.ChangedElsewhere -> stringResource(R.string.adguard_settings_error_changed_elsewhere)
    is AdGuardBlocklistsNotice.Failed -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(notice.error))
}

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

private fun previewOwn(id: Int, name: String, state: AdGuardCustomListState, rules: Long? = 40) =
    AdGuardBlocklist("custom_$id", name, "Kept by hand", rules, System.currentTimeMillis() - 86_400_000L, customState = state)

private val previewCustom = previewState.copy(
    account = previewState.account?.copy(hasAdGuardWebApi = true),
    usage = AdGuardUsage(45, 100),
    entries = previewState.entries + AdGuardListEntry("custom_1", true) + AdGuardListEntry("custom_2", true),
    catalog = previewCatalog + listOf(
        previewOwn(1, "Family list", AdGuardCustomListState.Working),
        previewOwn(2, "Everything I found", AdGuardCustomListState.OverLimit, 12_000),
        previewOwn(3, "Old list", AdGuardCustomListState.Broken),
        previewOwn(4, "New list", AdGuardCustomListState.Checking, null),
    ),
)

@Composable
private fun PreviewPage(state: AdGuardBlocklistsUiState) = AdnsTheme {
    AdGuardBlocklistsContent(state, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {})
}

@Composable
private fun PreviewCatalog(state: AdGuardBlocklistsUiState, query: String = "") = AdnsTheme {
    AdGuardBlocklistCatalogContent(state, query, {}, {}, {}, {}, {}, {}, {})
}

@Preview(name = "AdGuard blocklists · light", showBackground = true, heightDp = 1100)
@Preview(name = "AdGuard blocklists · dark", showBackground = true, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistsPreview() = PreviewPage(previewState)

@Preview(name = "AdGuard blocklists · own lists · light", showBackground = true, heightDp = 1500)
@Preview(name = "AdGuard blocklists · own lists · dark", showBackground = true, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard blocklists · own lists · 200 % font", showBackground = true, heightDp = 2200, fontScale = 2f)
@Composable
private fun AdGuardBlocklistsCustomPreview() = PreviewPage(previewCustom)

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
