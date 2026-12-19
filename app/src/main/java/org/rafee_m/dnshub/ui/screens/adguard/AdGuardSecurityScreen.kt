package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageViewModel

/** A row's title and description, in the dashboard's wording (D15). */
private data class Labels(@param:StringRes val title: Int, @param:StringRes val description: Int)

/** The four protections under the Security switch, in the website's order. */
private val protections: List<Pair<AdGuardBooleanSetting, Labels>> = listOf(
    AdGuardSettingRegistry.blockDangerousDomains to
        Labels(R.string.adguard_security_dangerous, R.string.adguard_security_dangerous_description),
    AdGuardSettingRegistry.blockNewlyRegisteredDomains to
        Labels(R.string.adguard_security_nrd, R.string.adguard_security_nrd_description),
    AdGuardSettingRegistry.typosquatting to
        Labels(R.string.adguard_security_typosquatting, R.string.adguard_security_typosquatting_description),
    AdGuardSettingRegistry.homoglyph to
        Labels(R.string.adguard_security_homoglyph, R.string.adguard_security_homoglyph_description),
)

/**
 * Settings → Security: the website's *Security* page for the AdGuard server being configured (screens design §7.6;
 * plan 2026-12-17, Task 3). The Security switch, then its four protections, shown but not changeable while it is
 * off. Each switch moves at once and goes back with a message if AdGuard didn't take it.
 */
@Composable
fun AdGuardSecurityScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardSettingsPageViewModel = viewModel(
        key = "adguard-security",
        factory = AdGuardSettingsPageViewModel.factory(AdGuardSettingRegistry.security),
    )
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.open() }

    val noticeText = state.notice?.let { noticeText(it) }
    LaunchedEffect(noticeText) {
        if (noticeText == null) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(noticeText)
        } finally {
            viewModel.consumeNotice()
        }
    }

    AdGuardSecurityContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onChange = viewModel::set,
        snackbarHostState = snackbarHostState,
    )
}

@Composable
fun AdGuardSecurityContent(
    state: AdGuardSettingsPageUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.security),
        description = state.serverName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        loadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (state.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (state.loaded) securityItems(state, onChange)
    }
}

private fun LazyListScope.securityItems(state: AdGuardSettingsPageUiState, onChange: (AdGuardBooleanSetting, Boolean) -> Unit) {
    val idle = state.saving == null
    val master = AdGuardSettingRegistry.securityEnabled
    val masterValue = state.values[master.id]
    item(key = "master") {
        Column(Modifier.padding(bottom = 12.dp)) {
            ToggleSettingRow(
                title = stringResource(R.string.security),
                description = stringResource(R.string.adguard_security_description),
                checked = masterValue == true,
                enabled = idle && masterValue != null,
                saving = state.saving == master.id,
                toggle = { value, change -> Switch(checked = value, onCheckedChange = change) },
                onCheckedChange = { onChange(master, it) },
            )
        }
    }
    if (masterValue == false) {
        item(key = "off-hint") { AdGuardNoticeCard(stringResource(R.string.adguard_security_off_hint), Icons.Filled.Info) }
    }
    item(key = "protections") {
        Column(Modifier.padding(bottom = 20.dp)) {
            protections.forEachIndexed { index, (setting, labels) ->
                val value = state.values[setting.id]
                ToggleSettingRow(
                    title = stringResource(labels.title),
                    description = stringResource(labels.description),
                    checked = value == true,
                    position = segmentPosition(index, protections.size),
                    enabled = idle && masterValue == true && value != null,
                    saving = state.saving == setting.id,
                    toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
                    onCheckedChange = { onChange(setting, it) },
                )
            }
        }
    }
}

private fun LazyListScope.loadStateItems(
    state: AdGuardSettingsPageUiState,
    onRetry: () -> Unit,
    onSignInAgain: () -> Unit,
) = adGuardLoadStateItems(state.loading, state.error, onRetry, onSignInAgain)

/**
 * The first load's spinner, and the error card (with "Sign in" when AdGuard refused the account); as on Devices.
 * Shared by the AdGuard server settings pages (Security, Blocklists).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.adGuardLoadStateItems(
    loading: Boolean,
    error: AdGuardLoadError?,
    onRetry: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    if (loading) {
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(modifier = Modifier.size(64.dp))
            }
        }
    }
    error?.let { shown ->
        item {
            Column(Modifier.padding(bottom = 16.dp)) {
                when (shown) {
                    AdGuardLoadError.SignedOut -> LoadingError(
                        message = stringResource(R.string.adguard_error_signed_out),
                        onAction = onSignInAgain,
                        actionLabel = stringResource(R.string.sign_in),
                    )
                    AdGuardLoadError.Offline -> LoadingError(
                        message = stringResource(R.string.network_error_please_try_again),
                        onAction = onRetry,
                    )
                    AdGuardLoadError.Unknown -> LoadingError(
                        message = stringResource(R.string.unknown_error),
                        onAction = onRetry,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AdGuardNoticeCard(text: String, icon: ImageVector) {
    Column(Modifier.padding(bottom = 16.dp)) {
        ExpressiveCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun noticeText(notice: AdGuardSettingsNotice): String = when (notice) {
    is AdGuardSettingsNotice.Failed -> stringResource(
        when (notice.error) {
            AdGuardSettingWriteError.Offline -> R.string.network_error_please_try_again
            AdGuardSettingWriteError.NotAllowed -> R.string.adguard_settings_error_not_allowed
            AdGuardSettingWriteError.Gone -> R.string.adguard_settings_error_gone
            AdGuardSettingWriteError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
            AdGuardSettingWriteError.Unknown -> R.string.unknown_error
        },
    )
}

// --- Previews (not seen on a phone; plan Task 3) ---

private val previewState = AdGuardSettingsPageUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Default", signedIn = true),
    values = mapOf(
        AdGuardSettingRegistry.securityEnabled.id to true,
        AdGuardSettingRegistry.blockDangerousDomains.id to true,
        AdGuardSettingRegistry.blockNewlyRegisteredDomains.id to false,
        AdGuardSettingRegistry.typosquatting.id to false,
        AdGuardSettingRegistry.homoglyph.id to true,
    ),
    loaded = true,
)

@Composable
private fun PreviewContent(state: AdGuardSettingsPageUiState) {
    AdnsTheme {
        AdGuardSecurityContent(state = state, onBack = {}, onRefresh = {}, onSignInAgain = {}, onChange = { _, _ -> })
    }
}

@Preview(name = "AdGuard security · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard security · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSecurityPreview() = PreviewContent(previewState)

@Preview(name = "AdGuard security · off · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard security · off · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSecurityOffPreview() = PreviewContent(
    previewState.copy(values = previewState.values + (AdGuardSettingRegistry.securityEnabled.id to false)),
)

@Preview(name = "AdGuard security · saving · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard security · saving · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSecuritySavingPreview() = PreviewContent(
    previewState.copy(
        values = previewState.values + (AdGuardSettingRegistry.blockNewlyRegisteredDomains.id to true),
        saving = AdGuardSettingRegistry.blockNewlyRegisteredDomains.id,
    ),
)

@Preview(name = "AdGuard security · offline · light", showBackground = true)
@Preview(name = "AdGuard security · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSecurityOfflinePreview() = PreviewContent(
    AdGuardSettingsPageUiState(account = previewState.account, error = AdGuardLoadError.Offline),
)

@Preview(name = "AdGuard security · server gone · light", showBackground = true)
@Preview(name = "AdGuard security · server gone · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSecurityGonePreview() = PreviewContent(
    AdGuardSettingsPageUiState(account = previewState.account, gone = true),
)
