package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlockingMode
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.toBlockingMode
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardBlockingAnswer
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLinkState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageViewModel

/** What is open over the page. An enum can be saved, so a rotation doesn't close it. */
private enum class AdvancedOverlay { Answer, Ttl, Link }

/**
 * Settings → Advanced: the *Advanced* part of the website's server settings for the AdGuard server being configured (screens
 * design §7.5; plan 2026-12-25-adguard-advanced, Task 3). How blocked requests are answered, which ways around the server are
 * closed, whether addresses are logged, and whether new devices may add themselves.
 *
 * The two values open a dialog, everything else is a switch. Each change is saved at once and goes back with a message if
 * AdGuard didn't take it, as on the other pages. Nothing here can cut this phone off, so nothing is asked first.
 */
@Composable
fun AdGuardAdvancedScreen(onBack: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel: AdGuardSettingsPageViewModel = viewModel(
        key = "adguard-advanced",
        factory = AdGuardSettingsPageViewModel.factory(AdGuardSettingRegistry.advanced),
    )
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.open() }

    val noticeText = state.notice?.let { adGuardSettingsNoticeText(it) }
    LaunchedEffect(noticeText) {
        if (noticeText == null) return@LaunchedEffect
        try {
            snackbarHostState.showSnackbar(noticeText)
        } finally {
            viewModel.consumeNotice()
        }
    }

    var overlay by rememberSaveable { mutableStateOf<AdvancedOverlay?>(null) }
    AdGuardAdvancedContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onChange = viewModel::set,
        onAnswer = { overlay = AdvancedOverlay.Answer },
        onTtl = { overlay = AdvancedOverlay.Ttl },
        onLink = { overlay = AdvancedOverlay.Link },
        snackbarHostState = snackbarHostState,
    )

    // A dialog stays open, with what was typed, while another change runs: `setValue` says `false` then.
    val busy = state.saving != null
    val settings = state.settings
    when (overlay) {
        AdvancedOverlay.Answer -> OverlayFor(settings?.blockingMode, onMissing = { overlay = null }) { stored ->
            AdGuardAnswerDialog(
                stored = stored,
                busy = busy,
                onSave = { if (viewModel.setValue(AdGuardSettingRegistry.blockingAnswer, it.toBlockingMode())) overlay = null },
                onDismiss = { overlay = null },
            )
        }
        AdvancedOverlay.Ttl -> OverlayFor(settings?.blockTtlSeconds, onMissing = { overlay = null }) { stored ->
            AdGuardTtlDialog(
                stored = stored,
                busy = busy,
                onSave = { if (viewModel.setValue(AdGuardSettingRegistry.blockTtl, it)) overlay = null },
                onDismiss = { overlay = null },
            )
        }
        AdvancedOverlay.Link -> {
            // Switched off on the website or another phone meanwhile, or not known any more: the sheet goes, and its link with it.
            val serverId = state.account?.profileId?.takeIf { state.linkState == AdGuardLinkState.Ready }
            OverlayFor(serverId, onMissing = { overlay = null }) {
                // Asked again when the sheet opens and whenever the app comes back to it.
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(lifecycle, viewModel) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.refresh() } }
                AdGuardLinkSheet(autoConnect = true, serverId = it, onDismiss = { overlay = null })
            }
        }
        null -> Unit
    }
}

/** Shows [content] while what it is about is known, and closes it otherwise, so it can't pop up later by itself. */
@Composable
private fun <T : Any> OverlayFor(value: T?, onMissing: () -> Unit, content: @Composable (T) -> Unit) =
    if (value != null) content(value) else LaunchedEffect(Unit) { onMissing() }

@Composable
fun AdGuardAdvancedContent(
    state: AdGuardSettingsPageUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    onAnswer: () -> Unit,
    onTtl: () -> Unit,
    onLink: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_advanced_title),
        description = state.serverName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(state, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (state.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (state.loaded) advancedItems(state, onChange, onAnswer, onTtl, onLink)
    }
}

private fun LazyListScope.advancedItems(
    state: AdGuardSettingsPageUiState,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    onAnswer: () -> Unit,
    onTtl: () -> Unit,
    onLink: () -> Unit,
) {
    item(key = "blocked") {
        AdGuardGroup(stringResource(R.string.adguard_advanced_blocked_group)) {
            ValueRow(
                title = stringResource(R.string.adguard_advanced_answer),
                value = state.settings?.blockingMode?.let { blockingAnswerText(it) },
                position = segmentPosition(0, 2),
                onClick = onAnswer,
            )
            ValueRow(
                title = stringResource(R.string.adguard_advanced_ttl),
                value = state.settings?.blockTtlSeconds?.toString(),
                position = segmentPosition(1, 2),
                onClick = onTtl,
            )
        }
    }
    item(key = "bypass") {
        AdGuardGroup(
            stringResource(R.string.adguard_advanced_bypass_group),
            stringResource(R.string.adguard_advanced_bypass_description),
        ) {
            AdvancedSwitch(
                state, AdGuardSettingRegistry.blockPrivateRelay, segmentPosition(0, 3), onChange,
                title = stringResource(R.string.adguard_advanced_relay),
                description = stringResource(R.string.adguard_advanced_relay_description),
            )
            AdvancedSwitch(
                state, AdGuardSettingRegistry.blockFirefoxCanary, segmentPosition(1, 3), onChange,
                title = stringResource(R.string.adguard_advanced_canary),
                description = stringResource(R.string.adguard_advanced_canary_description),
            )
            AdvancedSwitch(
                state, AdGuardSettingRegistry.blockChromePrefetch, segmentPosition(2, 3), onChange,
                title = stringResource(R.string.adguard_advanced_prefetch),
                description = stringResource(R.string.adguard_advanced_prefetch_description),
            )
        }
    }
    item(key = "privacy") {
        AdGuardGroup(stringResource(R.string.adguard_advanced_privacy_group)) {
            val texts = listOfNotNull(
                stringResource(R.string.adguard_advanced_log_ip_description),
                stringResource(R.string.adguard_advanced_log_ip_stay),
                // The official log has no field for the address (measured 2026-12-25).
                if (state.account?.hasAdGuardWebApi == false) stringResource(R.string.adguard_advanced_log_ip_key) else null,
            )
            AdvancedSwitch(
                state, AdGuardSettingRegistry.logIpAddresses, SegmentPosition.Single, onChange,
                title = stringResource(R.string.adguard_advanced_log_ip),
                description = texts.joinToString(" "),
            )
        }
    }
    item(key = "devices") {
        AdGuardGroup(stringResource(R.string.adguard_devices_title)) {
            AdvancedSwitch(
                state, AdGuardSettingRegistry.autoConnectDevices, segmentPosition(0, 2), onChange,
                title = stringResource(R.string.adguard_advanced_auto_connect),
                description = stringResource(R.string.adguard_advanced_auto_connect_description),
            )
            val link = state.linkState
            Column(Modifier.unavailable(link != AdGuardLinkState.Ready)) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_advanced_link),
                    description = stringResource(
                        when (link) {
                            AdGuardLinkState.Ready -> R.string.adguard_advanced_link_entry
                            AdGuardLinkState.SwitchOff -> R.string.adguard_advanced_link_off
                            AdGuardLinkState.Unknown -> R.string.adguard_advanced_unknown
                        },
                    ),
                    position = segmentPosition(1, 2),
                    enabled = link == AdGuardLinkState.Ready,
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onLink,
                )
            }
        }
    }
}

/** A setting with a value, changed in a dialog. [value] is `null` when it couldn't be read: then there is nothing to change. */
@Composable
private fun ValueRow(title: String, value: String?, position: SegmentPosition, onClick: () -> Unit) =
    Column(Modifier.unavailable(value == null)) {
        NavigationSettingRow(
            title = title,
            description = value ?: stringResource(R.string.adguard_advanced_unknown),
            position = position,
            enabled = value != null,
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            onClick = onClick,
        )
    }

@Composable
private fun AdvancedSwitch(
    state: AdGuardSettingsPageUiState,
    setting: AdGuardBooleanSetting,
    position: SegmentPosition,
    onChange: (AdGuardBooleanSetting, Boolean) -> Unit,
    title: String,
    description: String,
) {
    val value = state.values[setting.id]
    // An unknown switch looks like "off", so it has to say that it isn't known.
    Column(Modifier.unavailable(value == null)) {
        ToggleSettingRow(
            title = title,
            description = if (value == null) stringResource(R.string.adguard_advanced_unknown) else description,
            checked = value == true,
            position = position,
            enabled = state.saving == null && value != null,
            saving = state.saving == setting.id,
            toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
            onCheckedChange = { onChange(setting, it) },
        )
    }
}

/** "Zero IP address", "Custom IP: 203.0.113.9"…; an answer AdGuard adds later has no name here. */
@Composable
internal fun blockingAnswerText(mode: AdGuardBlockingMode): String = when (val answer = mode.answer) {
    null -> stringResource(R.string.adguard_advanced_answer_other)
    AdGuardBlockingAnswer.CustomIp ->
        stringResource(R.string.adguard_advanced_answer_custom_value, listOfNotNull(mode.ipv4, mode.ipv6).joinToString(", "))
    else -> stringResource(answer.title())
}

// --- Previews (not seen on a phone; plan Task 3) ---

internal val previewAdvancedState = AdGuardSettingsPageUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "d37dacd6", "Default", signedIn = true, hasAdGuardWebApi = true),
    values = AdGuardSettingRegistry.advanced.associate { it.id to true } + (AdGuardSettingRegistry.logIpAddresses.id to false),
    settings = AdGuardServerSettingsSnapshot(blockTtlSeconds = 10, blockingMode = AdGuardBlockingMode("NULL_IP")),
    loaded = true,
)

@Composable
private fun PreviewContent(state: AdGuardSettingsPageUiState) = AdnsTheme {
    AdGuardAdvancedContent(state, onBack = {}, onRefresh = {}, onSignInAgain = {}, onChange = { _, _ -> }, onAnswer = {}, onTtl = {}, onLink = {})
}

@Preview(name = "AdGuard advanced · light", showBackground = true, heightDp = 1300)
@Preview(name = "AdGuard advanced · dark", showBackground = true, heightDp = 1300, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAdvancedPreview() = PreviewContent(previewAdvancedState)

@Preview(name = "AdGuard advanced · API key, links off, custom answer · light", showBackground = true, heightDp = 1300)
@Preview(name = "AdGuard advanced · API key, links off, custom answer · dark", showBackground = true, heightDp = 1300, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAdvancedKeyPreview() = PreviewContent(
    previewAdvancedState.copy(
        account = previewAdvancedState.account?.copy(email = null, hasAdGuardWebApi = false),
        values = previewAdvancedState.values + (AdGuardSettingRegistry.autoConnectDevices.id to false),
        settings = AdGuardServerSettingsSnapshot(blockTtlSeconds = 3600, blockingMode = AdGuardBlockingMode("CUSTOM_IP", "203.0.113.9", "2001:db8::9")),
    ),
)

@Preview(name = "AdGuard advanced · values unknown · light", showBackground = true, heightDp = 1300)
@Preview(name = "AdGuard advanced · values unknown · dark", showBackground = true, heightDp = 1300, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAdvancedUnknownPreview() =
    PreviewContent(previewAdvancedState.copy(values = emptyMap(), settings = AdGuardServerSettingsSnapshot()))

@Preview(name = "AdGuard advanced · offline · light", showBackground = true)
@Preview(name = "AdGuard advanced · offline · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardAdvancedOfflinePreview() =
    PreviewContent(AdGuardSettingsPageUiState(account = previewAdvancedState.account, error = AdGuardLoadError.Offline))

@Preview(name = "AdGuard advanced · 200 % font", showBackground = true, heightDp = 2600, widthDp = 360, fontScale = 2f)
@Composable
private fun AdGuardAdvancedLargeFontPreview() = PreviewContent(previewAdvancedState)
