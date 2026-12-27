package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.AdGuardServiceGroup
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardCategoryRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServiceRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.filterServiceRows

// Settings → Parental control and its Services page (screens design §7.9 as corrected 2026-12-19; plan
// 2026-12-19-adguard-parental, Task 4). Built like the Blocklists pages (the reference): the shared scaffold, load and
// error items, a master switch with a hint while it is off, segmented switch rows, navigation rows. As on the website,
// the protections stay changeable while Parental control is off (AdGuard plan §0.13 K7); the sub-pages say why nothing
// applies and offer "Enable".

/** One ViewModel for every Parental page (same key), so a sub-page's change is on the main page on the way back. */
@Composable
internal fun parentalViewModel(): AdGuardParentalViewModel =
    viewModel(key = AdGuardParentalViewModel.KEY, factory = AdGuardParentalViewModel.factory)

/** The question before Parental control wakes a category that holds AdGuard's own address; on every page that can switch it on. */
@Composable
internal fun ParentalQuestion(state: AdGuardParentalUiState, viewModel: AdGuardParentalViewModel) {
    val asked = state.asking ?: return
    AdGuardPhoneLockoutDialog(
        server = state.page.serverName,
        certain = asked.certain,
        byCategory = asked.certain,
        onConfirm = viewModel::confirm,
        onDismiss = viewModel::dismiss,
    )
}

/** Shows the ViewModel's one-off message in the snackbar, then clears it. */
@Composable
internal fun ParentalNoticeEffect(state: AdGuardParentalUiState, viewModel: AdGuardParentalViewModel, host: SnackbarHostState) {
    val text = state.page.notice?.let { adGuardSettingsNoticeText(it) }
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
fun AdGuardParentalScreen(
    onBack: () -> Unit,
    onSchedule: () -> Unit,
    onServices: () -> Unit,
    onCategories: () -> Unit,
    onSignInAgain: (AccountId) -> Unit,
) {
    val viewModel = parentalViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel) { viewModel.open() }
    ParentalNoticeEffect(state, viewModel, snackbarHostState)
    ParentalQuestion(state, viewModel)

    AdGuardParentalContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onChange = viewModel::set,
        onSchedule = onSchedule,
        onServices = onServices,
        onCategories = {
            if (state.categoriesInApp) {
                onCategories()
            } else {
                state.page.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("parental/categories", it)) }
            }
        },
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun AdGuardParentalContent(
    state: AdGuardParentalUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    onSchedule: () -> Unit,
    onServices: () -> Unit,
    onCategories: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    val page = state.page
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_parental_title),
        description = parentalServerLine(page),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(page, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (page.loaded) parentalItems(state, onChange, onSchedule, onServices, onCategories)
    }
}

/** The three protections in the website's order, with their dashboard labels (D15). */
private val protections = listOf(
    Triple(AdGuardSettingRegistry.blockAdultWebsites, R.string.adguard_parental_adult, R.string.adguard_parental_adult_description),
    Triple(AdGuardSettingRegistry.safeSearch, R.string.adguard_parental_safe_search, R.string.adguard_parental_safe_search_description),
    Triple(AdGuardSettingRegistry.youtubeRestricted, R.string.adguard_parental_youtube, R.string.adguard_parental_youtube_description),
)

private fun LazyListScope.parentalItems(
    state: AdGuardParentalUiState,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    onSchedule: () -> Unit,
    onServices: () -> Unit,
    onCategories: () -> Unit,
) {
    val page = state.page
    val idle = !state.busy
    val master = AdGuardSettingRegistry.parentalEnabled
    val masterValue = state.enabled
    item(key = "master") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.adguard_parental_title),
                description = stringResource(R.string.adguard_parental_description),
                checked = masterValue == true,
                enabled = idle && masterValue != null,
                saving = state.savingEnabled,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = { onChange(master, it) },
            )
        }
    }
    if (masterValue == false) {
        item(key = "off-hint") { AdGuardNoticeCard(stringResource(R.string.adguard_parental_off_hint), Icons.Filled.Info) }
    }
    // Right under the switch, as on the website (Slice 8.7 Task 5).
    item(key = "schedule") {
        Column(Modifier.padding(bottom = 20.dp)) {
            NavigationSettingRow(
                title = stringResource(R.string.adguard_parental_schedule),
                description = stringResource(R.string.adguard_parental_schedule_description),
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                onClick = onSchedule,
            )
        }
    }
    item(key = "protections") {
        Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            protections.forEachIndexed { index, (setting, title, description) ->
                val value = page.values[setting.id]
                ToggleSettingRow(
                    title = stringResource(title),
                    description = stringResource(description),
                    checked = value == true,
                    position = segmentPosition(index, protections.size),
                    // Changeable while Parental control is off, as on the website (K7): it applies once it is on.
                    enabled = idle && value != null,
                    saving = page.saving == setting.id,
                    toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
                    onCheckedChange = { onChange(setting, it) },
                )
            }
        }
    }
    item(key = "more") {
        Column(Modifier.padding(bottom = 24.dp)) {
            NavigationSettingRow(
                title = stringResource(R.string.adguard_parental_services),
                description = state.blockedCount?.let {
                    pluralStringResource(R.plurals.adguard_parental_services_blocked, it, it)
                } ?: stringResource(R.string.adguard_parental_services_description),
                position = segmentPosition(0, 2),
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                onClick = onServices,
            )
            Spacer(Modifier.height(4.dp))
            // AdGuard shows the categories only to a password sign-in; with an API key the row opens the website.
            NavigationSettingRow(
                title = stringResource(R.string.adguard_parental_categories),
                description = state.categoriesBlocked?.let { pluralStringResource(R.plurals.adguard_parental_categories_blocked, it, it) }
                    ?: stringResource(
                        if (state.categoriesInApp) R.string.adguard_parental_categories_description else R.string.adguard_parental_categories_description_api_key,
                    ),
                position = segmentPosition(1, 2),
                trailing = {
                    Icon(
                        if (state.categoriesInApp) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                    )
                },
                onClick = onCategories,
            )
        }
    }
}

@Composable
fun AdGuardParentalServicesScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel = parentalViewModel()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    // The search text is no secret, so it may survive rotation and process death (CLAUDE.md §9).
    var query by rememberSaveable { mutableStateOf("") }
    var groups by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(viewModel) { viewModel.open() }
    ParentalNoticeEffect(state, viewModel, snackbarHostState)
    ParentalQuestion(state, viewModel)

    AdGuardParentalServicesContent(
        state = state,
        query = query,
        onQueryChange = { query = it },
        chosenGroups = groups,
        onGroup = { groups = if (it in groups) groups - it else groups + it },
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onEnable = viewModel::enable,
        onServiceChange = viewModel::setServiceBlocked,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun AdGuardParentalServicesContent(
    state: AdGuardParentalUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    chosenGroups: List<String>,
    onGroup: (String) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onEnable: () -> Unit,
    onServiceChange: (String, Boolean) -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    val page = state.page
    // Derived once per change of the inputs, not on every recomposition (no work in composition, CLAUDE.md §9).
    // A group the catalog no longer has must not hide everything behind a chip that isn't there.
    val chosen = remember(state.serviceGroups, chosenGroups) { chosenGroups.filter { it in state.serviceGroups }.toSet() }
    val rows = remember(state.services, query, chosen) { state.services?.let { filterServiceRows(it, query, chosen) } }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_parental_services),
        description = parentalServerLine(page),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        // Read fine but without the list: an error, never an empty list (AdGuard plan §0.10 H3).
        val error = page.error ?: AdGuardLoadError.Unknown.takeIf { state.servicesUnknown }
        adGuardLoadStateItems(page.loading, error, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (!page.loaded || rows == null) return@SettingsScreenScaffold
        parentalOffNotice(state, onEnable)
        val idle = !state.busy
        item(key = "search") { AdGuardSearchField(query, onQueryChange) }
        if (state.serviceGroups.isNotEmpty()) {
            item(key = "groups") { ServiceGroupChips(state.serviceGroups, chosen, onGroup) }
        }
        itemsIndexed(rows, key = { _, row -> "service-${row.id}" }) { index, row ->
            ServiceRow(
                row = row,
                position = segmentPosition(index, rows.size),
                last = index == rows.lastIndex,
                enabled = idle,
                saving = state.savingService == row.id,
                onChange = { onServiceChange(row.id, it) },
            )
        }
        if (rows.isEmpty()) {
            item(key = "nothing") {
                AdGuardNoticeCard(stringResource(R.string.adguard_blocklists_nothing_found), Icons.Filled.SearchOff)
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

/** On a sub-page while Parental control is off: why nothing applies, and "Enable" (as the website, K7). */
internal fun LazyListScope.parentalOffNotice(state: AdGuardParentalUiState, onEnable: () -> Unit) {
    if (state.enabled != false) return
    item(key = "off-notice") {
        AdGuardNoticeCard(
            text = stringResource(R.string.adguard_parental_disabled_warning),
            icon = Icons.Filled.Info,
            actionLabel = stringResource(R.string.adguard_parental_enable),
            actionEnabled = !state.busy,
            onAction = onEnable,
        )
    }
}

/** The website's chips: they only narrow the list, several at once show the services of either. One row, as in Logs, so the list stays near. */
@Composable
private fun ServiceGroupChips(groups: List<String>, chosen: Set<String>, onGroup: (String) -> Unit) {
    val scroll = rememberScrollState()
    // In the order of the names shown, as on the website; a group the app doesn't know has only its id.
    val named = groups.map { id -> id to (AdGuardServiceGroup.fromApi(id)?.let { stringResource(it.label()) } ?: id) }.sortedBy { it.second.lowercase() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp).fadeWhereMoreFollows(scroll).horizontalScroll(scroll),
    ) {
        named.forEach { (id, name) ->
            val on = id in chosen
            FilterChip(
                selected = on,
                onClick = { onGroup(id) },
                label = { Text(name) },
                // The check mark as well as the colour says which are on.
                leadingIcon = if (on) {
                    { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

private fun AdGuardServiceGroup.label(): Int = when (this) {
    AdGuardServiceGroup.Ai -> R.string.adguard_service_group_ai
    AdGuardServiceGroup.Cdn -> R.string.adguard_service_group_cdn
    AdGuardServiceGroup.Dating -> R.string.adguard_service_group_dating
    AdGuardServiceGroup.Gambling -> R.string.adguard_service_group_gambling
    AdGuardServiceGroup.Gaming -> R.string.adguard_service_group_gaming
    AdGuardServiceGroup.Hosting -> R.string.adguard_service_group_hosting
    AdGuardServiceGroup.Messenger -> R.string.adguard_service_group_messaging
    AdGuardServiceGroup.Privacy -> R.string.adguard_service_group_privacy
    AdGuardServiceGroup.Shopping -> R.string.adguard_service_group_shopping
    AdGuardServiceGroup.Social -> R.string.adguard_service_group_social
    AdGuardServiceGroup.Software -> R.string.adguard_service_group_development
    AdGuardServiceGroup.Streaming -> R.string.adguard_service_group_streaming
}

@Composable
private fun ServiceRow(
    row: AdGuardServiceRow,
    position: org.rafee_m.dnshub.ui.components.SegmentPosition,
    last: Boolean,
    enabled: Boolean,
    saving: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val name = row.name ?: stringResource(R.string.adguard_parental_services_unknown)
    Column(Modifier.padding(bottom = if (last) 0.dp else 4.dp)) {
        ToggleSettingRow(
            title = name,
            description = row.id.takeIf { row.name == null },
            checked = row.blocked,
            position = position,
            enabled = enabled,
            saving = saving,
            leading = { LetterBadge(row.name ?: row.id, Modifier.size(40.dp)) },
            toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
            onCheckedChange = onChange,
        )
    }
}

@Composable
internal fun parentalServerLine(page: AdGuardSettingsPageUiState): String =
    page.serverName?.let { stringResource(R.string.adguard_devices_server, it) } ?: stringResource(R.string.adguard_no_server)

// --- Previews (not seen on a phone; plan Task 4) ---

internal val previewParentalAccount =
    Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true)

@Preview(name = "AdGuard parental · password sign-in · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental · password sign-in · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalPasswordPreview() = PreviewMain(
    previewParental().let {
        it.copy(
            page = it.page.copy(account = previewParentalAccount.copy(hasAdGuardWebApi = true)),
            categories = listOf(AdGuardCategoryRow("gambling", AdGuardParentalCategory.Gambling, true)),
        )
    },
)

private fun previewParental(enabled: Boolean = true) = AdGuardParentalUiState(
    page = AdGuardSettingsPageUiState(
        account = previewParentalAccount,
        values = mapOf(
            AdGuardSettingRegistry.parentalEnabled.id to enabled,
            AdGuardSettingRegistry.blockAdultWebsites.id to true,
            AdGuardSettingRegistry.safeSearch.id to true,
            AdGuardSettingRegistry.youtubeRestricted.id to false,
        ),
        loaded = true,
    ),
    services = listOf(
        AdGuardServiceRow("4chan", "4chan", false),
        AdGuardServiceRow("chatgpt", "ChatGPT", true),
        AdGuardServiceRow("discord", "Discord", false),
        AdGuardServiceRow("tiktok", "TikTok", true),
        AdGuardServiceRow("retired_service", null, true),
    ),
    blockedCount = 3,
)

@Composable
private fun PreviewMain(state: AdGuardParentalUiState) = AdnsTheme {
    AdGuardParentalContent(state, {}, {}, {}, { _, _ -> }, {}, {}, {})
}

@Composable
private fun PreviewServices(state: AdGuardParentalUiState, query: String = "", groups: List<String> = emptyList()) = AdnsTheme {
    AdGuardParentalServicesContent(state, query, {}, groups, {}, {}, {}, {}, {}, { _, _ -> })
}

@Preview(name = "AdGuard parental services · groups · light", showBackground = true)
@Preview(name = "AdGuard parental services · groups · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalServicesGroupsPreview() = PreviewServices(
    previewParental().copy(
        services = listOf(AdGuardServiceRow("chatgpt", "ChatGPT", true, "ai"), AdGuardServiceRow("claude", "Claude", false, "ai")),
        serviceGroups = AdGuardServiceGroup.entries.map { it.apiValue },
    ),
    groups = listOf("ai"),
)

@Preview(name = "AdGuard parental · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalPreview() = PreviewMain(previewParental())

@Preview(name = "AdGuard parental · off · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental · off · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalOffPreview() = PreviewMain(previewParental(enabled = false))

@Preview(name = "AdGuard parental · saving · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental · saving · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalSavingPreview() = PreviewMain(
    previewParental().let { it.copy(page = it.page.copy(saving = AdGuardSettingRegistry.safeSearch.id)) },
)

@Preview(name = "AdGuard parental · offline · light", showBackground = true)
@Preview(name = "AdGuard parental · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalOfflinePreview() = PreviewMain(
    AdGuardParentalUiState(page = AdGuardSettingsPageUiState(account = previewParentalAccount, error = AdGuardLoadError.Offline)),
)

@Preview(name = "AdGuard parental · 200% font", showBackground = true, heightDp = 1400, fontScale = 2f)
@Composable
private fun AdGuardParentalLargeFontPreview() = PreviewMain(previewParental())

@Preview(name = "AdGuard parental services · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental services · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalServicesPreview() = PreviewServices(previewParental())

@Preview(name = "AdGuard parental services · off · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard parental services · off · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalServicesOffPreview() = PreviewServices(previewParental(enabled = false))

@Preview(name = "AdGuard parental services · nothing found · light", showBackground = true)
@Preview(name = "AdGuard parental services · nothing found · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardParentalServicesNothingFoundPreview() = PreviewServices(previewParental(), query = "zzz")
