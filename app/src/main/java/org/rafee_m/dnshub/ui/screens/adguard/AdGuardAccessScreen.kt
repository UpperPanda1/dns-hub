package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessChange
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessKind
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRow
import org.rafee_m.dnshub.domain.adguard.adGuardAccessRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccessUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccessViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState

/** An entry the user opened: `null` for a new one. */
private data class OpenAccessEntry(val list: AdGuardAccessList, val stored: String?) {
    override fun toString(): String = "OpenAccessEntry($list)"
}

/**
 * Settings → Access settings: the website's *Access settings* page for the AdGuard server being configured (screens design
 * §7.10; plan 2026-12-24-adguard-access, Task 4).
 *
 * Its switch, "Block known scanners", the account's counter, then the three lists, each with "+" in its title row (as the days
 * of the pause schedule). Every entry says what it covers. Tap an entry to edit it, the bin deletes it after a confirmation.
 *
 * A change that would lock this phone or the app out is asked about first ([AdGuardLockoutDialog]). The change is kept as a
 * value while the question is open, over the dialog it came from, so "Cancel" returns to what was typed.
 */
@Composable
fun AdGuardAccessScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardAccessViewModel = viewModel(key = "adguard-access", factory = AdGuardAccessViewModel.factory)
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.open() }

    val noticeText = state.page.notice?.let { adGuardSettingsNoticeText(it) }
    LaunchedEffect(noticeText) {
        if (noticeText == null) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(noticeText)
        } finally {
            viewModel.consumeNotice()
        }
    }

    // Plain `remember`, as the other AdGuard pages keep their dialogs: entries are personal and stay out of saved state.
    var editing by remember { mutableStateOf<OpenAccessEntry?>(null) }
    var deleting by remember { mutableStateOf<AdGuardAccessChange.Remove?>(null) }
    var asking by remember { mutableStateOf<Pair<AdGuardAccessChange, AdGuardAccessRisk>?>(null) }

    /** Makes [change] and closes what it came from; while another change runs, everything stays open. */
    fun make(change: AdGuardAccessChange) {
        if (!viewModel.apply(change)) return
        editing = null
        deleting = null
        asking = null
    }

    /** Asks first when [change] would lock out. */
    fun request(change: AdGuardAccessChange, otherwise: () -> Unit = { make(change) }) {
        val risk = viewModel.risk(change)
        if (risk == null) otherwise() else asking = change to risk
    }

    AdGuardAccessContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onEnabledChange = { request(AdGuardAccessChange.Enable(it)) },
        onBlockScannersChange = viewModel::setBlockScanners,
        onAdd = { editing = OpenAccessEntry(it, stored = null) },
        onEdit = { list, row -> editing = OpenAccessEntry(list, row.stored) },
        onDelete = { list, row ->
            // One question is enough: the one about the lockout replaces the ordinary confirmation.
            val change = AdGuardAccessChange.Remove(list, row.stored)
            request(change, otherwise = { deleting = change })
        },
        snackbarHostState = snackbarHostState,
    )

    val busy = state.page.saving != null
    editing?.let { open ->
        key(open) {
            AdGuardAccessDialog(
                list = open.list,
                editing = open.stored,
                busy = busy,
                room = state.roomFor(open.list),
                check = { viewModel.check(open.list, it, replacing = open.stored) },
                onSubmit = { request(AdGuardAccessChange.Save(open.list, it, replacing = open.stored)) },
                onDismiss = { editing = null },
            )
        }
    }
    deleting?.let { change ->
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_access_delete_title),
            body = change.stored,
            confirmLabel = stringResource(R.string.adguard_user_rules_delete),
            confirmEnabled = !busy,
            onConfirm = { make(change) },
            onDismiss = { deleting = null },
        )
    }
    asking?.let { (change, risk) ->
        val removed = (change as? AdGuardAccessChange.Remove)?.stored
        AdGuardLockoutDialog(risk = risk, busy = busy, removed = removed, onConfirm = { make(change) }, onDismiss = { asking = null })
    }
}

/**
 * Asked before a change that could leave this phone, or DNS Hub, without a way to undo it: with Private DNS on, both find
 * AdGuard through the server that is being changed. Says what happens and how to get back. Also used for user rules.
 *
 * @param removed the entry or rule that would be deleted: this question takes the place of "Delete entry", so it names it.
 * @param byCategory the reason is the blocked category "Software", which the user may have set for something else entirely.
 */
@Composable
internal fun AdGuardLockoutDialog(
    risk: AdGuardAccessRisk,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    removed: String? = null,
    byCategory: Boolean = false,
) {
    val (title, text) = when (risk) {
        AdGuardAccessRisk.Everybody -> R.string.adguard_lockout_everybody_title to R.string.adguard_lockout_everybody
        AdGuardAccessRisk.AllowedRemoved -> R.string.adguard_lockout_allowed_title to R.string.adguard_lockout_allowed
        AdGuardAccessRisk.AdGuardItself -> R.string.adguard_lockout_adguard_title to R.string.adguard_lockout_adguard
        AdGuardAccessRisk.ExceptionGoes -> R.string.adguard_lockout_exception_title to R.string.adguard_lockout_exception
    }
    DestructiveConfirmationDialog(
        title = stringResource(title),
        body = listOfNotNull(removed, softwareReason(byCategory), stringResource(text), stringResource(R.string.adguard_lockout_way_back)).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.adguard_lockout_confirm),
        confirmEnabled = !busy,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun softwareReason(byCategory: Boolean): String? = if (byCategory) stringResource(R.string.adguard_lockout_software) else null

/**
 * The question before this phone comes under a server's Access settings, user rules and blocked categories again, though neither is changed: protection goes
 * on, *Use on this phone*, other protocols are allowed.
 *
 * @param server its name; `null` when it isn't known.
 * @param byCategory it is the blocked category "Software" and nothing else.
 * @param cause what the change has to do with it, where that isn't plain; only said while it isn't [certain].
 * @param certain a rule or that category does block AdGuard's address; otherwise the server may refuse the phone, or its settings couldn't be read.
 */
@Composable
internal fun AdGuardPhoneLockoutDialog(
    server: String?,
    certain: Boolean,
    byCategory: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cause: String? = null,
) =
    if (certain) {
        AdGuardLockoutDialog(AdGuardAccessRisk.AdGuardItself, busy = false, onConfirm = onConfirm, onDismiss = onDismiss, byCategory = byCategory)
    } else {
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_lockout_phone_title),
            body = listOfNotNull(
                cause,
                softwareReason(byCategory),
                stringResource(R.string.adguard_move_may_cut_off, server ?: stringResource(R.string.adguard_lockout_its_server)),
                stringResource(R.string.adguard_lockout_way_back),
            ).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.adguard_lockout_confirm),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

@Composable
fun AdGuardAccessContent(
    state: AdGuardAccessUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onBlockScannersChange: (Boolean) -> Unit,
    onAdd: (AdGuardAccessList) -> Unit,
    onEdit: (AdGuardAccessList, AdGuardAccessRow) -> Unit,
    onDelete: (AdGuardAccessList, AdGuardAccessRow) -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    val page = state.page
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_access_title),
        description = page.serverName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(page, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (page.loaded) {
            stoppingEntry(state)
            accessSwitches(state, onEnabledChange, onBlockScannersChange)
            AdGuardAccessList.entries.forEach { list ->
                accessList(list, state.rows(list), enabled = page.saving == null, onAdd, onEdit, onDelete)
            }
        }
    }
}

/** On top, because it concerns every page of this server, not only this one: nothing changed anywhere takes effect. */
private fun LazyListScope.stoppingEntry(state: AdGuardAccessUiState) {
    val entry = state.lists.values.flatten().firstOrNull { it.kind == AdGuardAccessKind.StopsServer } ?: return
    item(key = "stops-server") {
        AdGuardNoticeCard(stringResource(R.string.adguard_access_stops_server, entry.stored), Icons.Filled.ErrorOutline)
    }
}

private fun LazyListScope.accessSwitches(
    state: AdGuardAccessUiState,
    onEnabledChange: (Boolean) -> Unit,
    onBlockScannersChange: (Boolean) -> Unit,
) {
    val page = state.page
    val master = AdGuardSettingRegistry.accessEnabled
    val masterValue = page.values[master.id]
    val scanners = AdGuardSettingRegistry.blockKnownScanners
    val scannersValue = page.values[scanners.id]
    item(key = "master") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.adguard_access_title),
                description = stringResource(R.string.adguard_access_description),
                checked = masterValue == true,
                enabled = page.saving == null && masterValue != null,
                saving = page.saving == master.id,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = onEnabledChange,
            )
        }
    }
    if (masterValue == false) {
        item(key = "off-hint") { AdGuardNoticeCard(stringResource(R.string.adguard_access_off_hint), Icons.Filled.Info) }
    }
    // As on the website, everything below can be changed while Access is off: prepare first, then switch on.
    item(key = "scanners") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.adguard_access_scanners),
                description = stringResource(R.string.adguard_access_scanners_description),
                checked = scannersValue == true,
                enabled = page.saving == null && scannersValue != null,
                saving = page.saving == scanners.id,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = onBlockScannersChange,
            )
        }
    }
    state.usage?.let { usage ->
        item(key = "count") {
            val count = stringResource(R.string.adguard_access_count, usage.rules.used, usage.rules.limit)
            val note = stringResource(R.string.adguard_access_count_note)
            AdGuardNoticeCard("$count\n$note", Icons.Filled.Info)
        }
    }
}

/** One list: its title row with "+", then its entries. [rows] is `null` when the list couldn't be read. */
private fun LazyListScope.accessList(
    list: AdGuardAccessList,
    rows: List<AdGuardAccessRow>?,
    enabled: Boolean,
    onAdd: (AdGuardAccessList) -> Unit,
    onEdit: (AdGuardAccessList, AdGuardAccessRow) -> Unit,
    onDelete: (AdGuardAccessList, AdGuardAccessRow) -> Unit,
) {
    val size = 1 + rows.orEmpty().size
    item(key = list.name) {
        val title = stringResource(list.title())
        ResourceSettingRow(
            title = title,
            description = stringResource(if (rows == null) R.string.adguard_access_unknown else list.description()),
            position = segmentPosition(0, size),
            enabled = enabled && rows != null,
            titleContent = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            },
            trailing = {
                if (rows != null) {
                    IconButton(onClick = { onAdd(list) }, enabled = enabled) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.adguard_access_add_to, title))
                    }
                }
            },
            alignment = Alignment.CenterVertically,
            onClick = { if (enabled && rows != null) onAdd(list) },
        )
        Spacer(Modifier.height(if (size == 1) 20.dp else 4.dp))
    }
    // AdGuard keeps repeated entries, so the position is part of the key.
    itemsIndexed(rows.orEmpty(), key = { index, row -> "${list.name}\u0000$index\u0000${row.stored}" }) { index, row ->
        val last = index == size - 2
        Column(Modifier.padding(bottom = if (last) 20.dp else 4.dp)) {
            ResourceSettingRow(
                title = row.stored,
                description = stringResource(row.kind.label()),
                position = segmentPosition(index + 1, size),
                enabled = enabled,
                titleContent = {
                    Text(
                        text = row.stored,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailing = {
                    IconButton(onClick = { onDelete(list, row) }, enabled = enabled) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.adguard_access_delete_entry, row.stored))
                    }
                },
                alignment = Alignment.CenterVertically,
                onClick = { if (enabled) onEdit(list, row) },
            )
        }
    }
}

internal fun AdGuardAccessList.title(): Int = when (this) {
    AdGuardAccessList.AllowedClients -> R.string.adguard_access_allowed_clients
    AdGuardAccessList.DisallowedClients -> R.string.adguard_access_disallowed_clients
    AdGuardAccessList.DisallowedDomains -> R.string.adguard_access_disallowed_domains
}

private fun AdGuardAccessList.description(): Int = when (this) {
    AdGuardAccessList.AllowedClients -> R.string.adguard_access_allowed_clients_description
    AdGuardAccessList.DisallowedClients -> R.string.adguard_access_disallowed_clients_description
    AdGuardAccessList.DisallowedDomains -> R.string.adguard_access_disallowed_domains_description
}

internal fun AdGuardAccessKind.label(): Int = when (this) {
    AdGuardAccessKind.Address -> R.string.adguard_access_kind_address
    AdGuardAccessKind.Range -> R.string.adguard_access_kind_range
    AdGuardAccessKind.Network -> R.string.adguard_access_kind_network
    AdGuardAccessKind.NameOnly -> R.string.adguard_access_kind_name_only
    AdGuardAccessKind.BelowOnly -> R.string.adguard_access_kind_below_only
    AdGuardAccessKind.NameAndBelow -> R.string.adguard_access_kind_name_and_below
    AdGuardAccessKind.NoEffect -> R.string.adguard_access_kind_no_effect
    AdGuardAccessKind.StopsServer -> R.string.adguard_access_kind_stops_server
    AdGuardAccessKind.Custom -> R.string.adguard_access_kind_custom
}

// --- Previews (not seen on a phone; plan Task 4) ---

private val previewLists = mapOf(
    AdGuardAccessList.AllowedClients to listOf("203.0.113.7"),
    AdGuardAccessList.DisallowedClients to listOf("AS1234", "192.168.0.0/24"),
    AdGuardAccessList.DisallowedDomains to listOf("||example.com^", "example.org", "*.example.net", "/^ads[0-9]+\\./", "münchen.de"),
).mapValues { (list, entries) -> entries.map { adGuardAccessRow(list, it) } }

private fun previewState(
    lists: Map<AdGuardAccessList, List<AdGuardAccessRow>> = previewLists,
    enabled: Boolean = true,
) = AdGuardAccessUiState(
    page = AdGuardSettingsPageUiState(
        account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
        values = mapOf(AdGuardSettingRegistry.accessEnabled.id to enabled, AdGuardSettingRegistry.blockKnownScanners.id to true),
        loaded = true,
    ),
    lists = lists,
    usage = AdGuardRulesUsage(AdGuardUsage(used = 7, limit = 100), servers = 2),
)

@Composable
private fun PreviewContent(state: AdGuardAccessUiState) = AdnsTheme {
    AdGuardAccessContent(
        state = state,
        onBack = {},
        onRefresh = {},
        onSignInAgain = {},
        onEnabledChange = {},
        onBlockScannersChange = {},
        onAdd = {},
        onEdit = { _, _ -> },
        onDelete = { _, _ -> },
    )
}

@Preview(name = "AdGuard access · light", showBackground = true, heightDp = 1500)
@Preview(name = "AdGuard access · dark", showBackground = true, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessPreview() = PreviewContent(previewState())

@Preview(name = "AdGuard access · off, empty · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard access · off, empty · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessEmptyPreview() = PreviewContent(previewState(previewLists.mapValues { emptyList() }, enabled = false))

@Preview(name = "AdGuard access · unknown lists · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard access · unknown lists · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessUnknownPreview() = PreviewContent(previewState(emptyMap()))

@Preview(name = "AdGuard access · saving · light", showBackground = true, heightDp = 1500)
@Preview(name = "AdGuard access · saving · dark", showBackground = true, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessSavingPreview() = PreviewContent(
    previewState().let { it.copy(page = it.page.copy(saving = AdGuardSettingRegistry.blockedClients.id)) },
)

@Preview(name = "AdGuard access · an entry stops the server · light", showBackground = true, heightDp = 1200)
@Preview(name = "AdGuard access · an entry stops the server · dark", showBackground = true, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessStopsServerPreview() = PreviewContent(
    previewState(mapOf(AdGuardAccessList.DisallowedClients to listOf(adGuardAccessRow(AdGuardAccessList.DisallowedClients, "AS4200000000")))),
)

@Preview(name = "AdGuard access · offline · light", showBackground = true)
@Preview(name = "AdGuard access · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAccessOfflinePreview() = PreviewContent(
    AdGuardAccessUiState(page = AdGuardSettingsPageUiState(account = previewState().page.account, error = AdGuardLoadError.Offline)),
)

@Preview(name = "AdGuard access · 200 % font", showBackground = true, heightDp = 2400, fontScale = 2f)
@Composable
private fun AdGuardAccessLargeFontPreview() = PreviewContent(previewState())

@Preview(name = "AdGuard lockout · light", showBackground = true)
@Preview(name = "AdGuard lockout · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLockoutPreview() = AdnsTheme {
    AdGuardLockoutDialog(risk = AdGuardAccessRisk.Everybody, busy = false, onConfirm = {}, onDismiss = {})
}

@Preview(name = "AdGuard lockout · 200 % font", showBackground = true, widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun AdGuardLockoutLargeFontPreview() = AdnsTheme {
    AdGuardLockoutDialog(risk = AdGuardAccessRisk.AllowedRemoved, busy = false, removed = "203.0.113.7", onConfirm = {}, onDismiss = {})
}

@Preview(name = "AdGuard lockout, the app itself · light", showBackground = true)
@Preview(name = "AdGuard lockout, the app itself · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLockoutAppPreview() = AdnsTheme {
    AdGuardLockoutDialog(risk = AdGuardAccessRisk.AdGuardItself, busy = false, onConfirm = {}, onDismiss = {})
}

@Preview(name = "AdGuard lockout by a category · light", showBackground = true)
@Preview(name = "AdGuard lockout by a category · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLockoutCategoryPreview() = AdnsTheme {
    AdGuardPhoneLockoutDialog("Kids", certain = true, byCategory = true, onConfirm = {}, onDismiss = {})
}

@Preview(name = "AdGuard, this phone may be refused · light", showBackground = true)
@Preview(name = "AdGuard, this phone may be refused · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPhoneLockoutPreview() = AdnsTheme { AdGuardPhoneLockoutDialog("Kids", certain = false, byCategory = false, onConfirm = {}, onDismiss = {}) }
