package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlockingMode
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardLeftOut
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsChange
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsPart
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.components.dialogs.BaseDialog
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsDialog
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsUiState

/** What an import would change, before it does. The website asks nothing and writes as soon as a file is chosen. */
@Composable
internal fun AdGuardSettingsImportDialog(
    dialog: AdGuardServerActionsDialog.Import,
    server: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = FormDialog(
    title = stringResource(R.string.adguard_actions_import_title),
    confirmLabel = stringResource(R.string.adguard_rules_import),
    submitting = busy,
    confirmEnabled = dialog.canConfirm,
    errorMessage = dialog.error?.let { actionErrorText(it) },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        dialog.created?.let { Text(stringResource(R.string.adguard_actions_file_from, fileTime(it))) }
        if (dialog.changes.isEmpty()) {
            Text(stringResource(R.string.adguard_actions_same, server))
        } else {
            Text(stringResource(R.string.adguard_actions_changes, server))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (line in changeLines(dialog.changes)) Text(line, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (dialog.linksStop) Text(stringResource(R.string.adguard_actions_links_stop))
        if (dialog.leftOut.isNotEmpty()) {
            Text(stringResource(R.string.adguard_actions_left_out, dialog.leftOut.map { (kind, count) -> countText(kind.plural(), count) }.joinToString(", ")))
        }
        dialog.stops?.let { Text(stringResource(R.string.adguard_actions_stops, it), color = MaterialTheme.colorScheme.error) }
    }
}

/** What a reset takes away, before it does. */
@Composable
internal fun AdGuardSettingsResetDialog(
    dialog: AdGuardServerActionsDialog.Reset,
    server: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val losses = dialog.losses.map { stringResource(R.string.adguard_actions_line, stringResource(it.part.title()), number.format(it.before)) }
    DestructiveConfirmationDialog(
        title = stringResource(R.string.adguard_actions_reset_title),
        body = listOfNotNull(
            stringResource(R.string.adguard_actions_reset_body, server),
            losses.takeIf { it.isNotEmpty() }?.let { (listOf(stringResource(R.string.adguard_actions_reset_losses)) + it).joinToString("\n") },
            if (dialog.linksStop) stringResource(R.string.adguard_actions_links_stop) else null,
            stringResource(R.string.adguard_actions_reset_back),
        ).joinToString("\n\n"),
        confirmLabel = stringResource(R.string.adguard_actions_reset_confirm),
        submitting = busy,
        errorMessage = dialog.error?.let { actionErrorText(it) },
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/**
 * Which devices go, and what that means for them. AdGuard's own sentence says "from your account"; only this server's go [live 2026-12-29], and it
 * doesn't say that they stay online without filtering.
 */
@Composable
internal fun AdGuardRemoveDevicesDialog(
    dialog: AdGuardServerActionsDialog.RemoveDevices,
    server: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = BaseDialog(
    title = stringResource(R.string.adguard_actions_remove_title),
    confirmLabel = stringResource(R.string.adguard_actions_remove_confirm),
    destructive = true,
    submitting = busy,
    errorMessage = dialog.error?.let { actionErrorText(it) },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val count = dialog.names.size
        Text(pluralStringResource(R.plurals.adguard_actions_remove_body, count, count, server, namesText(dialog.names)))
        dialog.phone?.let { Text(stringResource(R.string.adguard_actions_remove_phone, it), color = MaterialTheme.colorScheme.error) }
        Text(stringResource(R.string.adguard_actions_remove_unfiltered))
        if (dialog.comeBack) Text(stringResource(R.string.adguard_actions_remove_links))
    }
}

/** What goes off stands first: that is where protection can get lost. */
@Composable
private fun changeLines(changes: List<AdGuardSettingsChange>): List<String> {
    val number = remember { NumberFormat.getIntegerInstance() }
    val switched = changes.filterIsInstance<AdGuardSettingsChange.Switched>()
    val off = switched.filterNot { it.on }.map { stringResource(it.setting.title()) }
    val on = switched.filter { it.on }.map { stringResource(it.setting.title()) }
    val rest = changes.mapNotNull { change ->
        when (change) {
            is AdGuardSettingsChange.Switched -> null
            is AdGuardSettingsChange.Entries -> if (change.before == change.after) {
                stringResource(R.string.adguard_actions_entries_other, stringResource(change.part.title()), number.format(change.after))
            } else {
                stringResource(R.string.adguard_actions_entries, stringResource(change.part.title()), number.format(change.after), number.format(change.before))
            }
            is AdGuardSettingsChange.Answer ->
                stringResource(R.string.adguard_actions_line, stringResource(R.string.adguard_advanced_answer), blockingAnswerText(change.after))
            is AdGuardSettingsChange.Ttl ->
                stringResource(R.string.adguard_actions_line, stringResource(R.string.adguard_advanced_ttl), number.format(change.seconds))
            AdGuardSettingsChange.Other -> stringResource(R.string.adguard_actions_other)
        }
    }
    return listOfNotNull(
        off.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.adguard_server_switched_off, it.joinToString(", ")) },
        on.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.adguard_actions_switched_on, it.joinToString(", ")) },
    ) + rest
}

@StringRes
private fun AdGuardSettingsPart.title(): Int = when (this) {
    AdGuardSettingsPart.UserRules -> R.string.adguard_user_rules_title
    AdGuardSettingsPart.Blocklists -> R.string.adguard_blocklists_title
    AdGuardSettingsPart.Services -> R.string.adguard_actions_services
    AdGuardSettingsPart.Categories -> R.string.adguard_actions_categories
    AdGuardSettingsPart.AccessEntries -> R.string.adguard_actions_access
    AdGuardSettingsPart.Pauses -> R.string.adguard_actions_pauses
}

private fun AdGuardLeftOut.plural(): Int = when (this) {
    AdGuardLeftOut.Blocklists -> R.plurals.adguard_actions_n_blocklists
    AdGuardLeftOut.Services -> R.plurals.adguard_actions_n_services
    AdGuardLeftOut.Categories -> R.plurals.adguard_actions_n_categories
    AdGuardLeftOut.Settings -> R.plurals.adguard_actions_n_settings
}

/** The switch as its page names it; `AdGuardServerActionsTitlesTest` finds one that was forgotten. */
@StringRes
internal fun AdGuardBooleanSetting.title(): Int = requireNotNull(SWITCH_TITLES[this]) { "$this has no title" }

internal val SWITCH_TITLES: Map<AdGuardBooleanSetting, Int> = mapOf(
    AdGuardSettingRegistry.serverProtection to R.string.adguard_actions_protection,
    AdGuardSettingRegistry.securityEnabled to R.string.security,
    AdGuardSettingRegistry.blockDangerousDomains to R.string.adguard_security_dangerous,
    AdGuardSettingRegistry.blockNewlyRegisteredDomains to R.string.adguard_security_nrd,
    AdGuardSettingRegistry.typosquatting to R.string.adguard_security_typosquatting,
    AdGuardSettingRegistry.homoglyph to R.string.adguard_security_homoglyph,
    AdGuardSettingRegistry.filterListsEnabled to R.string.adguard_blocklists_title,
    AdGuardSettingRegistry.userRulesEnabled to R.string.adguard_user_rules_title,
    AdGuardSettingRegistry.parentalEnabled to R.string.adguard_parental_title,
    AdGuardSettingRegistry.blockAdultWebsites to R.string.adguard_parental_adult,
    AdGuardSettingRegistry.safeSearch to R.string.adguard_parental_safe_search,
    AdGuardSettingRegistry.youtubeRestricted to R.string.adguard_parental_youtube,
    AdGuardSettingRegistry.accessEnabled to R.string.adguard_access_title,
    AdGuardSettingRegistry.blockKnownScanners to R.string.adguard_access_scanners,
    AdGuardSettingRegistry.blockPrivateRelay to R.string.adguard_advanced_relay,
    AdGuardSettingRegistry.blockFirefoxCanary to R.string.adguard_advanced_canary,
    AdGuardSettingRegistry.blockChromePrefetch to R.string.adguard_advanced_prefetch,
    AdGuardSettingRegistry.logIpAddresses to R.string.adguard_advanced_log_ip,
    AdGuardSettingRegistry.autoConnectDevices to R.string.adguard_advanced_auto_connect,
)

@Composable
private fun fileTime(created: Instant): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(created, locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).format(created.atZone(ZoneId.systemDefault()))
    }
}

// --- Previews (not seen on a phone) ---

private val previewState = AdGuardServerActionsUiState(
    account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Main", signedIn = true, hasAdGuardWebApi = true),
)

private val previewFile = requireNotNull(AdGuardSettingsFile.of(JsonParser.parseString("{}") as JsonObject))

private fun previewImport(changes: List<AdGuardSettingsChange>) = AdGuardServerActionsDialog.Import(
    created = Instant.parse("2026-12-29T09:30:00Z"), changes = changes, leftOut = emptyMap(), given = JsonObject(), now = previewFile, target = previewFile,
)

internal val previewFullImport = previewImport(
    listOf(
        AdGuardSettingsChange.Switched(AdGuardSettingRegistry.parentalEnabled, false),
        AdGuardSettingsChange.Switched(AdGuardSettingRegistry.safeSearch, false),
        AdGuardSettingsChange.Switched(AdGuardSettingRegistry.accessEnabled, true),
        AdGuardSettingsChange.Entries(AdGuardSettingsPart.UserRules, 12, 3),
        AdGuardSettingsChange.Entries(AdGuardSettingsPart.Blocklists, 2, 2),
        AdGuardSettingsChange.Answer(AdGuardBlockingMode("NULL_IP")),
        AdGuardSettingsChange.Ttl(10),
        AdGuardSettingsChange.Other,
    ),
).copy(leftOut = mapOf(AdGuardLeftOut.Blocklists to 1, AdGuardLeftOut.Categories to 2))

internal val previewReset = AdGuardServerActionsDialog.Reset(
    losses = listOf(
        AdGuardSettingsChange.Entries(AdGuardSettingsPart.UserRules, 12, 0),
        AdGuardSettingsChange.Entries(AdGuardSettingsPart.AccessEntries, 3, 0),
        AdGuardSettingsChange.Entries(AdGuardSettingsPart.Pauses, 2, 0),
    ),
    linksStop = true,
    now = previewFile,
)

internal val previewRemoveDevices = AdGuardServerActionsDialog.RemoveDevices(
    names = listOf("Pixel 9", "Living room TV", "Tablet", "Laptop", "Printer"), phone = "Pixel 9", comeBack = true, ids = emptySet(),
)

@Preview(name = "Remove all devices · light", showBackground = true)
@Preview(name = "Remove all devices · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Remove all devices · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardRemoveDevicesPreview() = AdnsTheme { AdGuardRemoveDevicesDialog(previewRemoveDevices, "Main", false, {}, {}) }

@Composable
private fun PreviewPage(state: AdGuardServerActionsUiState) = AdnsTheme { AdGuardServerActionsContent(state, {}, {}, {}, {}, {}, {}, {}) }

@Preview(name = "Server actions · light", showBackground = true)
@Preview(name = "Server actions · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardServerActionsPreview() = PreviewPage(previewState)

@Preview(name = "Server actions · undo possible · light", showBackground = true)
@Preview(name = "Server actions · undo possible · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Server actions · undo possible · 200 % font", showBackground = true, widthDp = 360, heightDp = 1700, fontScale = 2f)
@Composable
private fun AdGuardServerActionsUndoPreview() = PreviewPage(previewState.copy(canUndo = AdGuardServerAction.Reset))

@Preview(name = "Server actions · reading · light", showBackground = true)
@Preview(name = "Server actions · reading · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardServerActionsBusyPreview() = PreviewPage(previewState.copy(busy = AdGuardServerAction.Reset))

@Preview(name = "Import settings · light", showBackground = true)
@Preview(name = "Import settings · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Import settings · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardSettingsImportPreview() = AdnsTheme { AdGuardSettingsImportDialog(previewFullImport, "Main", false, {}, {}) }

@Preview(name = "Import settings · nothing new · light", showBackground = true)
@Preview(name = "Import settings · nothing new · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSettingsImportSamePreview() = AdnsTheme { AdGuardSettingsImportDialog(previewImport(emptyList()), "Main", false, {}, {}) }

@Preview(name = "Import settings · refused, stopping entry · light", showBackground = true)
@Preview(name = "Import settings · refused, stopping entry · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardSettingsImportErrorPreview() = AdnsTheme {
    AdGuardSettingsImportDialog(previewFullImport.copy(stops = "AS4200000000", error = AdGuardServerActionError.ChangedElsewhere), "Main", false, {}, {})
}

@Preview(name = "Reset settings · light", showBackground = true)
@Preview(name = "Reset settings · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Reset settings · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardSettingsResetPreview() = AdnsTheme { AdGuardSettingsResetDialog(previewReset, "Main", false, {}, {}) }
