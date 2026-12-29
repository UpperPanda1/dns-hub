package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.LockPerson
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardOnOf
import org.rafee_m.dnshub.ui.screens.settings.SettingsEntrySwitch
import org.rafee_m.dnshub.ui.screens.settings.SettingsNavigationEntry
import org.rafee_m.dnshub.ui.screens.settings.SettingsNavigationGroup
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.SettingsViewModel.Page
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerGroupMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerGroupUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerGroupViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState

/**
 * The AdGuard server being configured, on the Settings tab (plan 2026-12-26-adguard-server-group, Task 5; the website's *Server settings*):
 * a row per page, in the website's order, with what is on there and, for five of them, the page's own switch.
 *
 * Until AdGuard has answered, and offline, the rows look the same without numbers and switches: Settings has to work without a connection.
 *
 * @param account signed in; without a server chosen there is only the row that chooses one.
 * @param onSwitch a page's switch was tapped. The row itself still opens the page.
 */
@Composable
internal fun AdGuardServerGroup(
    account: Account,
    state: AdGuardServerGroupUiState,
    onPage: (Page) -> Unit,
    onSwitch: (AdGuardBooleanSetting, Boolean) -> Unit,
) {
    val uriHandler = LocalUriHandler.current

    @Composable
    fun entry(title: Int, description: String, icon: ImageVector, page: Page, setting: AdGuardBooleanSetting? = null): SettingsNavigationEntry {
        val name = stringResource(title)
        return SettingsNavigationEntry(
            title = name,
            description = description,
            icon = icon,
            onClick = { onPage(page) },
            switch = setting?.let(state::isOn)?.let { on ->
                SettingsEntrySwitch(on = on, enabled = state.canSwitch, name = name, onChange = { onSwitch(setting, it) })
            },
        )
    }

    val server = entry(
        R.string.adguard_server_entry,
        account.profileName ?: account.profileId ?: stringResource(R.string.adguard_no_server),
        Icons.Filled.Dns,
        Page.ADGUARD_SERVERS,
    )
    // Everything else belongs to a server.
    val pages = if (account.profileId == null) emptyList() else listOf(
        entry(
            R.string.adguard_devices_title,
            state.devices?.let { stringResource(R.string.adguard_server_devices, it) } ?: stringResource(R.string.adguard_devices_entry_description),
            Icons.Filled.Devices,
            Page.ADGUARD_DEVICES,
        ),
        entry(
            R.string.adguard_blocklists_title,
            state.blocklists.text() ?: stringResource(R.string.adguard_blocklists_description),
            Icons.Filled.FilterList,
            Page.ADGUARD_BLOCKLISTS,
            AdGuardSettingRegistry.filterListsEnabled,
        ),
        entry(
            R.string.security,
            stringResource(R.string.adguard_security_description),
            Icons.Filled.Security,
            Page.ADGUARD_SECURITY,
            AdGuardSettingRegistry.securityEnabled,
        ),
        entry(
            R.string.adguard_parental_title,
            stringResource(R.string.adguard_parental_entry_description),
            Icons.Filled.FamilyRestroom,
            Page.ADGUARD_PARENTAL,
            AdGuardSettingRegistry.parentalEnabled,
        ),
        entry(
            R.string.adguard_user_rules_title,
            // Without rules it helps more to say what they are for than "0 of 0".
            state.userRules?.takeIf { it.all > 0 }.text() ?: stringResource(R.string.adguard_user_rules_entry_description),
            Icons.AutoMirrored.Filled.Rule,
            Page.ADGUARD_USER_RULES,
            AdGuardSettingRegistry.userRulesEnabled,
        ),
        entry(
            R.string.adguard_access_title,
            stringResource(R.string.adguard_access_entry_description),
            Icons.Filled.LockPerson,
            Page.ADGUARD_ACCESS,
            AdGuardSettingRegistry.accessEnabled,
        ),
        entry(
            R.string.adguard_advanced_title,
            stringResource(R.string.adguard_advanced_entry_description),
            Icons.Filled.Tune,
            Page.ADGUARD_ADVANCED,
        ),
        // The official API has none of these: with an API key they are on the website only.
        if (account.hasAdGuardWebApi) {
            entry(
                R.string.adguard_actions_title,
                stringResource(R.string.adguard_actions_entry_description),
                Icons.Filled.SettingsBackupRestore,
                Page.ADGUARD_SERVER_ACTIONS,
            )
        } else {
            SettingsNavigationEntry(
                title = stringResource(R.string.adguard_actions_title),
                description = stringResource(R.string.adguard_actions_entry_description_api_key),
                icon = Icons.Filled.SettingsBackupRestore,
                onClick = { uriHandler.openUri(adGuardServerSettingsUrl("server", account.profileId)) },
                website = true,
            )
        },
    )
    Column {
        SettingsNavigationGroup(title = stringResource(R.string.adguard_server_group), entries = listOf(server) + pages)
        if (state.filtersNothing && pages.isNotEmpty()) {
            Column(Modifier.padding(top = 8.dp)) {
                AdGuardNoticeCard(stringResource(R.string.adguard_server_filters_nothing), Icons.Filled.Warning, bottomSpace = 0.dp)
            }
        }
    }
}

/** "Enabled: 1 of 2", as on the website. */
@Composable
private fun AdGuardOnOf?.text(): String? = this?.let { stringResource(R.string.adguard_server_on_of, it.on, it.all) }

/**
 * Reading, questions and messages of the group. Outside the list: a row scrolled away takes its effects along, and "Undo" with them.
 * Like Home, the group is read again when the app comes back to it: the same switches are on AdGuard's website.
 */
@Composable
internal fun AdGuardServerGroupEffects(account: Account, state: AdGuardServerGroupUiState, viewModel: AdGuardServerGroupViewModel, snackbar: SnackbarHostState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle, account.id, account.profileId) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.open() }
    }

    state.asking?.let { question ->
        val offer = question.ownList
        if (offer != null) {
            AdGuardOwnListDialog(offer, onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
        } else if (question.risk != null) {
            AdGuardLockoutDialog(risk = question.risk, busy = false, byCategory = question.byCategory, onConfirm = { viewModel.confirm() }, onDismiss = viewModel::dismiss)
        } else {
            AdGuardPhoneLockoutDialog(account.profileName, certain = false, byCategory = false, onConfirm = { viewModel.confirm() }, onDismiss = viewModel::dismiss)
        }
    }

    AdGuardSettingsNoticeEffect(state.page.notice, snackbar, viewModel::consumeNotice)
    val message = state.message
    val text = when (message) {
        null -> null
        is AdGuardServerGroupMessage.SwitchedOff -> stringResource(R.string.adguard_server_switched_off, stringResource(message.setting.pageTitle()))
        is AdGuardServerGroupMessage.ChosenGone -> stringResource(R.string.adguard_servers_chosen_gone, message.nowConfigured)
    }
    val undo = stringResource(R.string.adguard_log_rule_undo).takeIf { message is AdGuardServerGroupMessage.SwitchedOff }
    LaunchedEffect(message) {
        if (text == null) return@LaunchedEffect
        // Long, and longer still when the user's accessibility settings ask for it.
        val result = snackbar.showSnackbar(text, undo, duration = SnackbarDuration.Long)
        // Only once it was really over: after a rotation it is shown again, with its action.
        if (result == SnackbarResult.ActionPerformed) viewModel.undo() else viewModel.consumeMessage()
    }
}

private fun AdGuardBooleanSetting.pageTitle(): Int = when (this) {
    AdGuardSettingRegistry.filterListsEnabled -> R.string.adguard_blocklists_title
    AdGuardSettingRegistry.securityEnabled -> R.string.security
    AdGuardSettingRegistry.parentalEnabled -> R.string.adguard_parental_title
    AdGuardSettingRegistry.userRulesEnabled -> R.string.adguard_user_rules_title
    else -> R.string.adguard_access_title
}

// --- Previews (not seen on a phone) ---

private val previewAccount =
    Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Main", signedIn = true, hasAdGuardWebApi = true)

private fun previewState(on: Boolean = true) = AdGuardServerGroupUiState(
    page = AdGuardSettingsPageUiState(
        account = previewAccount,
        values = AdGuardSettingRegistry.pageSwitches.associate { it.id to on },
        loaded = true,
    ),
    devices = 2,
    blocklists = AdGuardOnOf(1, 2),
    userRules = AdGuardOnOf(12, 14),
    filtersNothing = !on,
)

@Composable
private fun PreviewGroup(state: AdGuardServerGroupUiState, account: Account = previewAccount) =
    AdnsTheme { Surface { Column(Modifier.padding(16.dp)) { AdGuardServerGroup(account, state, {}, { _, _ -> }) } } }

@Preview(name = "AdGuard server group · light", showBackground = true)
@Preview(name = "AdGuard server group · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard server group · large font, narrow", showBackground = true, widthDp = 320, fontScale = 2f)
@Composable
private fun AdGuardServerGroupPreview() = PreviewGroup(previewState())

@Preview(name = "AdGuard server group · nothing filtered", showBackground = true)
@Composable
private fun AdGuardServerGroupOffPreview() = PreviewGroup(previewState(on = false))

@Preview(name = "AdGuard server group · offline", showBackground = true)
@Composable
private fun AdGuardServerGroupOfflinePreview() = PreviewGroup(AdGuardServerGroupUiState())

@Preview(name = "AdGuard server group · no server", showBackground = true)
@Composable
private fun AdGuardServerGroupNoServerPreview() = PreviewGroup(AdGuardServerGroupUiState(), previewAccount.copy(profileId = null, profileName = null))
