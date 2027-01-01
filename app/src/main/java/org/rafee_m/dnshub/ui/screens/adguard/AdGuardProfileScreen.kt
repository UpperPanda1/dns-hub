package org.rafee_m.dnshub.ui.screens.adguard

import android.app.Activity
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAppleProfile
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileEntryError
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileList
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileProtocol
import org.rafee_m.dnshub.domain.adguard.profileFileName
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileEntry
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileReady
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardProfileWork
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

/** How Apple calls its configuration profiles. */
private const val APPLE_PROFILE_TYPE = "application/x-apple-aspen-config"

internal class AdGuardProfileActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onSignInAgain: () -> Unit = {},
    val onProtocol: (AdGuardProfileProtocol) -> Unit = {},
    val onAdd: (AdGuardProfileList) -> Unit = {},
    val onEdit: (AdGuardProfileList, String) -> Unit = { _, _ -> },
    val onRemove: (AdGuardProfileList, String) -> Unit = { _, _ -> },
    val onSave: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onWebsite: () -> Unit = {},
)

/**
 * A device → Set up → *Profile for Apple devices* (plan 2027-01-01-profile-options-and-start, Task W3).
 *
 * Saving and sharing stand first, for most people need no option: with nothing chosen it is the website's "Download profile". Below is what the website
 * hides behind "Profile constructor".
 */
@Composable
fun AdGuardProfileScreen(deviceId: String, onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardProfileViewModel = viewModel(factory = AdGuardProfileViewModel.Factory)
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel, deviceId) { viewModel.open(deviceId) }
    DisposableEffect(viewModel, context) {
        // Not when Android only builds the page again, as after turning the phone.
        onDispose { if ((context as? Activity)?.isChangingConfigurations != true) viewModel.pageLeft() }
    }
    val saveAs = rememberFileSaver(
        type = APPLE_PROFILE_TYPE,
        name = profileFileName(state.device?.name.orEmpty()),
        onPlace = viewModel::saveFile,
        onNoApp = { viewModel.saveFile("") },
    )
    LaunchedEffect(state.ready) {
        val ready = state.ready ?: return@LaunchedEffect
        viewModel.readyHandled()
        when (ready) {
            AdGuardProfileReady.AskWhere -> saveAs()
            is AdGuardProfileReady.Share -> shareText(context, ready.link.reveal())
        }
    }
    val notice = state.notice?.let { profileNoticeText(it) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        try {
            snackbar.showSnackbar(notice)
        } finally {
            viewModel.consumeNotice()
        }
    }
    AdGuardProfileContent(
        state = state,
        snackbarHostState = snackbar,
        actions = AdGuardProfileActions(
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onSignInAgain = { state.account?.id?.let(onSignInAgain) },
            onProtocol = viewModel::setProtocol,
            onAdd = { viewModel.startEntry(it) },
            onEdit = viewModel::startEntry,
            onRemove = viewModel::remove,
            onSave = viewModel::createFile,
            onShare = viewModel::createLink,
            onWebsite = { state.device?.let { uriHandler.openUri(adGuardDeviceUrl(it.id, it.serverId.orEmpty())) } },
        ),
    )
    state.entry?.let { AdGuardProfileEntryDialog(it, onText = viewModel::setEntry, onConfirm = viewModel::confirmEntry, onDismiss = viewModel::dismissEntry) }
}

@Composable
internal fun AdGuardProfileContent(
    state: AdGuardProfileUiState,
    actions: AdGuardProfileActions,
    snackbarHostState: SnackbarHostState? = null,
) = SettingsScreenScaffold(
    onBack = actions.onBack,
    title = stringResource(R.string.adguard_profile_title),
    description = state.device?.name.orEmpty(),
    refreshing = state.refreshing,
    onRefresh = actions.onRefresh,
    snackbarHostState = snackbarHostState,
) {
    adGuardLoadStateItems(state.loading, state.error, onRetry = actions.onRefresh, onSignInAgain = actions.onSignInAgain)
    if (state.gone) item(key = "gone") { AdGuardNoticeCard(stringResource(R.string.adguard_device_gone), Icons.Filled.Info) }
    val device = state.device ?: return@SettingsScreenScaffold
    if (state.closed) {
        item(key = "closed") { AdGuardNoticeCard(stringResource(R.string.adguard_profile_closed), Icons.Filled.Warning) }
    } else {
        profileItems(state, device, actions)
    }
}

private fun LazyListScope.profileItems(state: AdGuardProfileUiState, device: AdGuardDevice, actions: AdGuardProfileActions) {
    val idle = state.working == null
    val tv = device.type == AdGuardDeviceType.SmartTv
    item(key = "get") {
        AdGuardGroup(stringResource(R.string.adguard_profile_get), stringResource(device.type.profileSteps())) {
            // An Apple TV takes only an address, so the file is of no use there.
            val rows = if (tv) 1 else 2
            if (!tv) {
                ResourceSettingRow(
                    title = stringResource(R.string.adguard_set_up_profile),
                    description = stringResource(if (state.working == AdGuardProfileWork.File) R.string.adguard_set_up_loading else R.string.adguard_profile_save_description),
                    leading = { Icon(Icons.Filled.Download, contentDescription = null) },
                    position = segmentPosition(0, rows),
                    alignment = Alignment.CenterVertically,
                    enabled = idle,
                    onClick = actions.onSave,
                )
            }
            ResourceSettingRow(
                title = stringResource(R.string.adguard_profile_share),
                description = stringResource(
                    when {
                        !state.canShare -> R.string.adguard_clear_api_key
                        state.working == AdGuardProfileWork.Link -> R.string.adguard_profile_share_working
                        else -> R.string.adguard_profile_share_description
                    },
                ),
                leading = { Icon(Icons.Filled.Share, contentDescription = null) },
                trailing = if (state.canShare) null else ({ Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) }),
                position = segmentPosition(rows - 1, rows),
                alignment = Alignment.CenterVertically,
                enabled = idle,
                onClick = if (state.canShare) actions.onShare else actions.onWebsite,
            )
        }
    }
    // Nothing on this page would use them: the website makes the link.
    if (tv && !state.canShare) return
    item(key = "protocol") {
        AdGuardGroup(stringResource(R.string.adguard_profile_protocol)) {
            AdGuardRadioRows(
                options = listOf(
                    AdGuardChoice(AdGuardProfileProtocol.Https, stringResource(R.string.adguard_dns_over_https)),
                    AdGuardChoice(AdGuardProfileProtocol.Tls, stringResource(R.string.adguard_dns_over_tls)),
                ),
                selected = state.profile.protocol,
                enabled = idle,
                onSelect = actions.onProtocol,
            )
        }
    }
    AdGuardProfileList.entries.forEach { list ->
        item(key = list) { Exceptions(list, state.profile.entries(list), idle, actions) }
    }
}

/** One of the two lists. Short, for everything in it was typed by hand. */
@Composable
private fun Exceptions(list: AdGuardProfileList, entries: List<String>, idle: Boolean, actions: AdGuardProfileActions) =
    AdGuardGroup(stringResource(list.title()), stringResource(list.description())) {
        entries.forEachIndexed { index, entry ->
            ResourceSettingRow(
                title = entry,
                leading = { Icon(list.icon(), contentDescription = null) },
                trailing = {
                    IconButton(onClick = { actions.onRemove(list, entry) }, enabled = idle) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.adguard_profile_remove, entry))
                    }
                },
                position = segmentPosition(index, entries.size + 1),
                alignment = Alignment.CenterVertically,
                enabled = idle,
                onClick = { actions.onEdit(list, entry) },
            )
        }
        ResourceSettingRow(
            title = stringResource(list.add()),
            leading = { Icon(Icons.Filled.Add, contentDescription = null) },
            position = segmentPosition(entries.size, entries.size + 1),
            alignment = Alignment.CenterVertically,
            enabled = idle,
            onClick = { actions.onAdd(list) },
        )
    }

@Composable
internal fun AdGuardProfileEntryDialog(entry: AdGuardProfileEntry, onText: (String) -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) = FormDialog(
    title = stringResource(if (entry.replacing == null) entry.list.add() else entry.list.title()),
    confirmLabel = stringResource(if (entry.replacing == null) R.string.add else R.string.save),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
) {
    // The dialog's own content doesn't scroll; the texts with a large font and the keyboard need it.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        val problem = entry.error?.let { profileEntryErrorText(it, entry.list, entry.wrong) }
        val hint = stringResource(if (entry.list == AdGuardProfileList.Wifi) R.string.adguard_profile_wifi_hint else R.string.adguard_profile_domains_hint)
        OutlinedTextField(
            value = entry.text,
            onValueChange = onText,
            label = { Text(stringResource(if (entry.list == AdGuardProfileList.Wifi) R.string.adguard_profile_wifi_label else R.string.adguard_profile_domains_label)) },
            isError = problem != null,
            supportingText = { Text(problem ?: hint) },
            // Several domains can be pasted, one per line.
            singleLine = entry.list == AdGuardProfileList.Wifi,
            maxLines = if (entry.list == AdGuardProfileList.Wifi) 1 else 5,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = if (entry.list == AdGuardProfileList.Wifi) ImeAction.Done else ImeAction.Default,
            ),
            keyboardActions = KeyboardActions(onDone = { onConfirm() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun AdGuardProfileList.icon(): ImageVector = when (this) {
    AdGuardProfileList.Wifi -> Icons.Filled.Wifi
    AdGuardProfileList.Domains -> Icons.Filled.Language
}

@StringRes
private fun AdGuardProfileList.title(): Int = when (this) {
    AdGuardProfileList.Wifi -> R.string.adguard_profile_wifi
    AdGuardProfileList.Domains -> R.string.adguard_profile_domains
}

@StringRes
private fun AdGuardProfileList.description(): Int = when (this) {
    AdGuardProfileList.Wifi -> R.string.adguard_profile_wifi_description
    AdGuardProfileList.Domains -> R.string.adguard_profile_domains_description
}

@StringRes
private fun AdGuardProfileList.add(): Int = when (this) {
    AdGuardProfileList.Wifi -> R.string.adguard_profile_wifi_add
    AdGuardProfileList.Domains -> R.string.adguard_profile_domains_add
}

/** What to do with it on the device, after AdGuard's guides (read 2026-12-26 and 2027-01-01). */
@StringRes
private fun AdGuardDeviceType.profileSteps(): Int = when (this) {
    AdGuardDeviceType.Mac -> R.string.adguard_set_up_mac
    AdGuardDeviceType.SmartTv -> R.string.adguard_profile_steps_tv
    else -> R.string.adguard_set_up_ios
}

@Composable
private fun profileEntryErrorText(error: AdGuardProfileEntryError, list: AdGuardProfileList, wrong: String?): String = when (error) {
    AdGuardProfileEntryError.Empty -> stringResource(if (list == AdGuardProfileList.Wifi) R.string.adguard_profile_wifi_empty else R.string.adguard_profile_domains_empty)
    AdGuardProfileEntryError.TooLong -> stringResource(R.string.adguard_profile_wifi_too_long)
    AdGuardProfileEntryError.Taken -> stringResource(R.string.adguard_profile_taken)
    AdGuardProfileEntryError.NotDomain -> stringResource(R.string.adguard_profile_not_domain, wrong.orEmpty())
}

@Composable
private fun profileNoticeText(notice: AdGuardProfileNotice): String = when (notice) {
    AdGuardProfileNotice.Saved -> stringResource(R.string.adguard_set_up_profile_saved)
    AdGuardProfileNotice.NotSaved -> stringResource(R.string.adguard_set_up_profile_not_saved)
    AdGuardProfileNotice.TooManyExceptions -> stringResource(R.string.adguard_profile_too_many)
    is AdGuardProfileNotice.Failed -> adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(notice.error))
}

// --- Previews (not seen on a phone) ---

private val previewAccount = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true, hasAdGuardWebApi = true)
private fun previewState(type: AdGuardDeviceType, name: String) =
    AdGuardProfileUiState(account = previewAccount, device = AdGuardDevice("d1", name, type, "s1", true, null, false, false))

@Preview(name = "Apple profile · iPhone · light", heightDp = 1100)
@Preview(name = "Apple profile · iPhone · dark", heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Apple profile · iPhone · 200 % font", heightDp = 2200, widthDp = 360, fontScale = 2f)
@Composable
private fun AdGuardProfilePreview() = AdnsTheme(service = DnsService.ADGUARD) {
    AdGuardProfileContent(
        previewState(AdGuardDeviceType.Ios, "Mia’s iPhone").copy(
            profile = AdGuardAppleProfile(AdGuardProfileProtocol.Https, listOf("Office"), listOf("bank.example", "intranet.example")),
        ),
        AdGuardProfileActions(),
    )
}

@Preview(name = "Apple profile · Apple TV, API key", heightDp = 1000)
@Composable
private fun AdGuardProfileTvPreview() = AdnsTheme(service = DnsService.ADGUARD) {
    AdGuardProfileContent(
        previewState(AdGuardDeviceType.SmartTv, "Living room").copy(account = previewAccount.copy(hasAdGuardWebApi = false)),
        AdGuardProfileActions(),
    )
}

@Preview(name = "Apple profile · wrong domain · light")
@Preview(name = "Apple profile · wrong domain · 200 % font", fontScale = 2f)
@Composable
private fun AdGuardProfileEntryPreview() = AdnsTheme(service = DnsService.ADGUARD) {
    AdGuardProfileEntryDialog(
        AdGuardProfileEntry(AdGuardProfileList.Domains, null, "bank.example\nnot_a_domain", AdGuardProfileEntryError.NotDomain, "not_a_domain"), {}, {}, {},
    )
}
