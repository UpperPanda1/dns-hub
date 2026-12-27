package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardCheckWay
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainVerdict
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionPart
import org.rafee_m.dnshub.domain.adguard.adGuardCheckWay
import org.rafee_m.dnshub.ui.components.DomainTitleText
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDomainAnswer
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDomainCheckError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDomainCheckUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDomainCheckViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPhoneSetting

/**
 * User rules → Check a domain (plan 2026-12-27-adguard-check-domain, Task 3): a device, a name, "Check"; then what the server does with the
 * name, by whom that was decided, and a row to the page where it is set. The website names only the kind of reason and leads nowhere.
 *
 * @param onOpen leads to the place where the answer is set.
 * @param onOpenDevices for a server without devices.
 */
@Composable
fun AdGuardDomainCheckScreen(
    onBack: () -> Unit,
    onOpen: (AdGuardCheckWay) -> Unit,
    onOpenDevices: () -> Unit,
    onSignInAgain: (AccountId) -> Unit,
) {
    val viewModel: AdGuardDomainCheckViewModel = viewModel(key = AdGuardDomainCheckViewModel.KEY, factory = AdGuardDomainCheckViewModel.factory)
    val state by viewModel.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel) { viewModel.open() }
    val leave = {
        viewModel.leave()
        onBack()
    }
    BackHandler(onBack = leave)

    AdGuardDomainCheckContent(
        state = state,
        onBack = leave,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.account?.id?.let(onSignInAgain) },
        onChoose = viewModel::choose,
        onType = viewModel::type,
        onCheck = viewModel::check,
        onOpen = { way ->
            if (way == AdGuardCheckWay.CustomBlocklists) {
                state.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("blocklist", it)) }
            } else {
                viewModel.leaveToChange()
                onOpen(way)
            }
        },
        onOpenDevices = onOpenDevices,
        onOpenWebsite = { state.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("userrules", it)) } },
    )
}

@Composable
fun AdGuardDomainCheckContent(
    state: AdGuardDomainCheckUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onChoose: (String) -> Unit,
    onType: (String) -> Unit,
    onCheck: () -> Unit,
    onOpen: (AdGuardCheckWay) -> Unit,
    onOpenDevices: () -> Unit,
    onOpenWebsite: () -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    // On a phone held sideways, or with a large font, the answer comes in below the screen: then the page moves to it.
    LaunchedEffect(state.answer, state.failure) {
        if (state.answer == null && state.failure == null) return@LaunchedEffect
        // The list has laid out the new item once the next frame is drawn.
        withFrameNanos { }
        val layout = scroll.layoutInfo
        val shown = layout.visibleItemsInfo.firstOrNull { it.key == ANSWER_KEY }
        if (shown == null || shown.offset + shown.size > layout.viewportEndOffset) {
            // The question is the item before it, whatever stands above (a spinner, an error).
            layout.visibleItemsInfo.firstOrNull { it.key == QUESTION_KEY }?.let { scroll.animateScrollToItem(it.index + 1) }
        }
    }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_check_title),
        description = state.account?.takeIf { it.profileId != null }?.profileName?.let { stringResource(R.string.adguard_devices_server, it) }
            ?: stringResource(R.string.adguard_no_server),
        refreshing = state.refreshing,
        onRefresh = onRefresh,
        scrollState = scroll,
    ) {
        adGuardLoadStateItems(state.loading, state.error, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        val devices = state.devices ?: return@SettingsScreenScaffold
        val device = state.device
        if (device == null) {
            item(key = "none") {
                AdGuardNoticeCard(
                    text = stringResource(R.string.adguard_check_no_devices),
                    icon = Icons.Filled.Devices,
                    actionLabel = stringResource(R.string.adguard_devices_title),
                    onAction = onOpenDevices,
                )
            }
            return@SettingsScreenScaffold
        }
        item(key = QUESTION_KEY) {
            Question(state, device, onChooseDevice = { choosing = true }, onType = onType, onCheck = onCheck)
        }
        answerItems(state, devices, onOpen, onOpenWebsite)
        item(key = "note") {
            Text(
                text = stringResource(R.string.adguard_check_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
    }
    val devices = state.devices.orEmpty()
    if (choosing && devices.isNotEmpty()) {
        DeviceDialog(devices, state.device?.id, state.thisPhone, onDismiss = { choosing = false }) {
            onChoose(it)
            choosing = false
        }
    }
}

private const val QUESTION_KEY = "question"
private const val ANSWER_KEY = "answer"

/** The website's form: which device, which name. */
@Composable
private fun Question(state: AdGuardDomainCheckUiState, device: AdGuardDevice, onChooseDevice: () -> Unit, onType: (String) -> Unit, onCheck: () -> Unit) {
    val focus = LocalFocusManager.current
    val submit = {
        // Away with the keyboard: the answer appears where it was.
        focus.clearFocus()
        onCheck()
    }
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.adguard_check_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NavigationSettingRow(
            title = stringResource(R.string.adguard_check_device),
            description = deviceLabel(device, state.thisPhone),
            leading = { Icon(Icons.Filled.Devices, contentDescription = null) },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            onClick = onChooseDevice,
        )
        OutlinedTextField(
            value = state.typed,
            onValueChange = onType,
            label = { Text(stringResource(R.string.adguard_check_domain_label)) },
            placeholder = { Text("example.org") },
            isError = state.invalid,
            singleLine = true,
            supportingText = if (state.invalid) ({ Text(stringResource(R.string.adguard_check_invalid)) }) else null,
            trailingIcon = if (state.typed.isEmpty()) {
                null
            } else {
                { IconButton(onClick = { onType("") }) { Icon(Icons.Filled.Clear, stringResource(R.string.adguard_check_clear)) } }
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        LogSheetButton(
            text = stringResource(R.string.adguard_check_button),
            icon = Icons.Filled.Search,
            onClick = submit,
            enabled = state.canCheck,
            busy = state.checking,
            colors = ButtonDefaults.buttonColors(),
        )
    }
}

private fun LazyListScope.answerItems(
    state: AdGuardDomainCheckUiState,
    devices: List<AdGuardDevice>,
    onOpen: (AdGuardCheckWay) -> Unit,
    onOpenWebsite: () -> Unit,
) {
    state.failure?.let { failure ->
        item(key = ANSWER_KEY) {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Failure(failure, onOpenWebsite) }
        }
    }
    // One of the two at most, so they can share a key.
    val answer = state.answer?.takeIf { state.failure == null } ?: return
    item(key = ANSWER_KEY) {
        Column(Modifier.padding(bottom = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            AnswerCard(answer, state.names)
        }
    }
    adGuardCheckWay(answer.verdict, answer.deviceId)?.let { way ->
        val website = way == AdGuardCheckWay.CustomBlocklists
        item(key = "way") {
            Column(Modifier.padding(bottom = 12.dp)) {
                NavigationSettingRow(
                    title = wayTitle(way, devices),
                    description = stringResource(
                        when {
                            answer.verdict is AdGuardDomainVerdict.NothingFiltered -> R.string.adguard_check_way_on
                            website -> R.string.adguard_check_way_website
                            else -> R.string.adguard_check_way
                        },
                    ),
                    trailing = {
                        Icon(if (website) Icons.AutoMirrored.Outlined.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    onClick = { onOpen(way) },
                )
            }
        }
    }
}

@Composable
private fun Failure(failure: AdGuardDomainCheckError, onOpenWebsite: () -> Unit) = when (failure) {
    AdGuardDomainCheckError.Offline -> AdGuardNoticeCard(stringResource(R.string.network_error_please_try_again), Icons.Filled.ErrorOutline)
    AdGuardDomainCheckError.DeviceGone -> AdGuardNoticeCard(stringResource(R.string.adguard_check_device_gone), Icons.Filled.ErrorOutline)
    AdGuardDomainCheckError.Unknown -> AdGuardNoticeCard(
        text = stringResource(R.string.adguard_check_failed),
        icon = Icons.AutoMirrored.Outlined.OpenInNew,
        actionLabel = stringResource(R.string.adguard_pause_open_website),
        onAction = onOpenWebsite,
    )
}

/** Laid out like the details of a request in Logs, with the website's words for the answer. */
@Composable
private fun AnswerCard(answer: AdGuardDomainAnswer, names: AdGuardLogNames) = DetailsCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LetterBadge(logBadgeName(answer.domain), Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        // The name that was really asked for, never cut off: from a pasted address only this part counts.
        DomainTitleText(
            domain = answer.domain,
            style = MaterialTheme.typography.titleLarge,
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.weight(1f),
        )
    }
    val verdict = answer.verdict
    val stopped = verdict == AdGuardDomainVerdict.RefusedByAccess ||
        verdict is AdGuardDomainVerdict.Answer && verdict.check.result == AdGuardLogResult.Blocked
    Text(
        text = stringResource(verdict.heading()),
        style = MaterialTheme.typography.titleMedium,
        color = if (stopped) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    verdict.note()?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
    if (verdict is AdGuardDomainVerdict.Answer) {
        val check = verdict.check
        Detail(
            Icons.AutoMirrored.Outlined.Rule,
            R.string.adguard_logs_reason,
            logReason(check.source, check.blocklistId, check.serviceId, check.categoryId, names),
        )
        // For adult sites and safe search the "rule" is only the name again, as in the log.
        Detail(Icons.Outlined.Code, R.string.adguard_logs_rule, check.rule?.takeIf { it != answer.domain })
    }
}

private fun AdGuardDomainVerdict.heading(): Int = when (this) {
    is AdGuardDomainVerdict.Answer -> when (check.result) {
        AdGuardLogResult.Processed -> R.string.adguard_check_processed
        AdGuardLogResult.Blocked -> R.string.adguard_check_blocked
        AdGuardLogResult.Unblocked -> R.string.adguard_check_unblocked
        AdGuardLogResult.Modified -> R.string.adguard_check_modified
    }
    is AdGuardDomainVerdict.NothingFiltered -> R.string.adguard_check_off
    AdGuardDomainVerdict.RefusedByAccess -> R.string.adguard_check_refused
    AdGuardDomainVerdict.ClientsRefused -> R.string.adguard_check_clients_refused
}

/** What the heading alone doesn't say. */
private fun AdGuardDomainVerdict.note(): Int? = when (this) {
    is AdGuardDomainVerdict.Answer -> when {
        check.result != AdGuardLogResult.Processed -> null
        protectionUnknown -> R.string.adguard_check_processed_note_unknown
        else -> R.string.adguard_check_processed_note
    }
    is AdGuardDomainVerdict.NothingFiltered -> when (offFor) {
        AdGuardProtectionPart.Account -> R.string.adguard_check_off_account
        AdGuardProtectionPart.Server -> R.string.adguard_check_off_server
        AdGuardProtectionPart.Device -> R.string.adguard_check_off_device
    }
    AdGuardDomainVerdict.RefusedByAccess -> R.string.adguard_check_refused_note
    AdGuardDomainVerdict.ClientsRefused -> R.string.adguard_check_clients_refused_note
}

/** The name of the page a row leads to; a device by its own name. */
@Composable
private fun wayTitle(way: AdGuardCheckWay, devices: List<AdGuardDevice>): String = when (way) {
    AdGuardCheckWay.UserRules -> stringResource(R.string.adguard_user_rules_title)
    AdGuardCheckWay.Blocklists -> stringResource(R.string.adguard_blocklists_title)
    AdGuardCheckWay.CustomBlocklists -> stringResource(R.string.adguard_blocklists_custom)
    AdGuardCheckWay.Services -> stringResource(R.string.adguard_parental_services)
    is AdGuardCheckWay.Category -> stringResource(R.string.adguard_parental_categories)
    AdGuardCheckWay.Security -> stringResource(R.string.security)
    AdGuardCheckWay.Parental -> stringResource(R.string.adguard_parental_title)
    AdGuardCheckWay.Access -> stringResource(R.string.adguard_access_title)
    AdGuardCheckWay.Home -> stringResource(R.string.home)
    is AdGuardCheckWay.Device -> devices.firstOrNull { it.id == way.id }?.name ?: stringResource(R.string.device)
}

/** "Pixel 9 · This phone". */
@Composable
private fun deviceLabel(device: AdGuardDevice, thisPhone: String?): String =
    listOfNotNull(device.name, stringResource(R.string.adguard_device_this_phone).takeIf { device.id == thisPhone }).joinToString(" · ")

/** Chosen first, taken over with "Select", like the choices on a device's page; a wrong tap changes nothing. */
@Composable
private fun DeviceDialog(devices: List<AdGuardDevice>, current: String?, thisPhone: String?, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    var selected by remember { mutableStateOf(current) }
    FormDialog(
        title = stringResource(R.string.adguard_check_device),
        confirmLabel = stringResource(R.string.adguard_check_device_select),
        confirmEnabled = selected != null,
        onConfirm = { selected?.let(onChoose) },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
            AdGuardRadioRows(devices.map { AdGuardChoice(it.id, deviceLabel(it, thisPhone)) }, selected, enabled = true) { selected = it }
        }
    }
}

// --- Previews (not seen on a phone) ---

private val previewDevices = listOf(
    AdGuardDevice("d1", "Pixel 9", AdGuardDeviceType.Android, "s1", true, PrivateDnsHostname.parse("d1.d.adguard-dns.com")),
    AdGuardDevice("d2", "Living room", AdGuardDeviceType.SmartTv, "s1", true, null),
)

internal fun previewDomainCheck(
    verdict: AdGuardDomainVerdict? = null,
    typed: String = "ads.example.net",
    devices: List<AdGuardDevice> = previewDevices,
) = AdGuardDomainCheckUiState(
    account = previewParentalAccount.copy(hasAdGuardWebApi = true),
    devices = devices,
    phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com"),
    typed = typed,
    answer = verdict?.let { AdGuardDomainAnswer(typed, "d1", it) },
    names = AdGuardLogNames(blocklists = mapOf("f1" to "AdGuard DNS filter")),
)

internal val previewBlockedByList = AdGuardDomainVerdict.Answer(
    AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Blocklist, blocklistId = "f1", rule = "||example.net^"),
)

@Composable
private fun PreviewCheck(state: AdGuardDomainCheckUiState) = AdnsTheme {
    AdGuardDomainCheckContent(state, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

@Preview(name = "AdGuard check · blocked by a list · light", showBackground = true, heightDp = 900)
@Preview(name = "AdGuard check · blocked by a list · dark", showBackground = true, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCheckBlockedPreview() = PreviewCheck(previewDomainCheck(previewBlockedByList))

@Preview(name = "AdGuard check · nothing blocks it · light", showBackground = true, heightDp = 900)
@Preview(name = "AdGuard check · nothing blocks it · dark", showBackground = true, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCheckProcessedPreview() =
    PreviewCheck(previewDomainCheck(AdGuardDomainVerdict.Answer(AdGuardDomainCheck(AdGuardLogResult.Processed))))

@Preview(name = "AdGuard check · unblocked", showBackground = true, heightDp = 900)
@Composable
private fun AdGuardCheckUnblockedPreview() = PreviewCheck(
    previewDomainCheck(AdGuardDomainVerdict.Answer(AdGuardDomainCheck(AdGuardLogResult.Unblocked, AdGuardLogSource.UserRule, rule = "@@||example.net^"))),
)

@Preview(name = "AdGuard check · protection off", showBackground = true, heightDp = 900)
@Composable
private fun AdGuardCheckOffPreview() = PreviewCheck(previewDomainCheck(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Device)))

@Preview(name = "AdGuard check · refused by Access", showBackground = true, heightDp = 900)
@Composable
private fun AdGuardCheckRefusedPreview() = PreviewCheck(previewDomainCheck(AdGuardDomainVerdict.RefusedByAccess))

@Preview(name = "AdGuard check · not a name", showBackground = true)
@Composable
private fun AdGuardCheckInvalidPreview() = PreviewCheck(previewDomainCheck(typed = "a b").copy(invalid = true))

@Preview(name = "AdGuard check · couldn't be checked", showBackground = true)
@Composable
private fun AdGuardCheckFailedPreview() = PreviewCheck(previewDomainCheck().copy(failure = AdGuardDomainCheckError.Unknown))

@Preview(name = "AdGuard check · no devices", showBackground = true)
@Composable
private fun AdGuardCheckNoDevicesPreview() = PreviewCheck(previewDomainCheck(typed = "", devices = emptyList()))

@Preview(name = "AdGuard check · offline", showBackground = true)
@Composable
private fun AdGuardCheckOfflinePreview() = PreviewCheck(previewDomainCheck(typed = "").copy(devices = null, error = AdGuardLoadError.Offline))

@Preview(name = "AdGuard check · 200% font", showBackground = true, widthDp = 320, heightDp = 1500, fontScale = 2f)
@Composable
private fun AdGuardCheckLargeFontPreview() = PreviewCheck(previewDomainCheck(previewBlockedByList))
