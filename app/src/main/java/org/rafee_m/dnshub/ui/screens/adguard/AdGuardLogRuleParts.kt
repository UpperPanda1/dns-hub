package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardCategoryLink
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleAction
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleOptions
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleWarning
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardOwnRule
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleReach
import org.rafee_m.dnshub.domain.adguard.adGuardLogRuleOptions
import org.rafee_m.dnshub.ui.components.BottomSheetDetailRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleDone
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleMessage
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleProblem
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleRunning
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice

/** What the details can do; one object, so the sheet doesn't pass six lambdas around. */
class AdGuardLogRuleActions(
    val onAct: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onCreate: () -> Unit = {},
    val onEnable: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCategory: (AdGuardCategoryLink) -> Unit = {},
    val onReport: (String) -> Unit = {},
)

/**
 * The own rule that decides about the site, and the buttons "Block domain" / "Unblock domain", "Remove rule" and "Create
 * rule" (plan 2026-12-23-adguard-log-rules, Task 3). What is offered is decided in `adGuardLogRuleOptions`; this only shows
 * it. The buttons look like the ones in the NextDNS log's details.
 */
@Composable
internal fun AdGuardLogRuleSection(state: AdGuardLogRuleUiState, serverName: String?, actions: AdGuardLogRuleActions) {
    val options = state.options
    var asking by remember(state.row?.key) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            // As high as the button that takes its place, so the page doesn't jump.
            state.loading && options == null -> Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            state.error != null -> AdGuardNoticeCard(
                text = stringResource(
                    when (state.error) {
                        AdGuardLoadError.Offline -> R.string.network_error_please_try_again
                        AdGuardLoadError.SignedOut -> R.string.adguard_error_signed_out
                        AdGuardLoadError.Unknown -> R.string.adguard_log_rule_unread
                    },
                ),
                icon = Icons.Filled.ErrorOutline,
                actionLabel = stringResource(R.string.retry),
                onAction = actions.onRetry,
                bottomSpace = 0.dp,
            )
            options != null -> {
                // On top, so it is in sight in the half-open sheet right after the tap that caused it.
                state.problem?.let { problem ->
                    Text(
                        text = logRuleProblemText(problem),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        // TalkBack reads it when it appears, wherever the focus is.
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (state.rulesOn == false) {
                    AdGuardNoticeCard(
                        text = stringResource(R.string.adguard_log_rule_disabled),
                        icon = Icons.Filled.Info,
                        actionLabel = stringResource(R.string.adguard_parental_enable),
                        actionEnabled = !state.saving,
                        onAction = actions.onEnable,
                        bottomSpace = 0.dp,
                    )
                }
                options.action?.let { action ->
                    ActionButton(
                        action = action,
                        name = options.name.orEmpty(),
                        serverName = serverName,
                        warning = options.warning,
                        state = state,
                        onClick = { if (action == AdGuardLogRuleAction.Unblock && options.warning == AdGuardLogRuleWarning.Dangerous) asking = true else actions.onAct() },
                    )
                }
                if (options.own != null || options.ruleGone) RelatedRule(options, state, actions.onRemove)
                if (options.name == null) {
                    AdGuardNoticeCard(stringResource(R.string.adguard_log_rule_no_name), Icons.Filled.Info, bottomSpace = 0.dp)
                } else {
                    LogSheetButton(
                        text = stringResource(R.string.adguard_log_rule_create),
                        icon = Icons.Outlined.Add,
                        enabled = !state.saving,
                        onClick = actions.onCreate,
                    )
                }
            }
        }
    }
    if (asking) {
        UnblockDangerousDialog(
            name = options?.name.orEmpty(),
            onConfirm = {
                asking = false
                actions.onAct()
            },
            onDismiss = { asking = false },
        )
    }
}

/** Asked before anything unblocks a site that AdGuard blocks as dangerous (R2): the button and "Create rule". */
@Composable
internal fun UnblockDangerousDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = DestructiveConfirmationDialog(
    title = stringResource(R.string.adguard_log_rule_dangerous_title),
    body = "$name\n\n${stringResource(R.string.adguard_log_rule_warning_dangerous)}",
    confirmLabel = stringResource(R.string.adguard_user_rules_type_unblock),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

/** The website's "Related rules": who decides **now**, in the user's own list, with "Remove rule". */
@Composable
private fun RelatedRule(options: AdGuardLogRuleOptions, state: AdGuardLogRuleUiState, onRemove: () -> Unit) = DetailsCard {
    Text(
        text = stringResource(R.string.adguard_log_rule_related),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    val own = options.own
    if (own == null) {
        Text(stringResource(R.string.adguard_log_rule_gone), style = MaterialTheme.typography.bodyMedium)
        return@DetailsCard
    }
    BottomSheetDetailRow(
        icon = Icons.AutoMirrored.Outlined.Rule,
        label = stringResource(
            when (own.effect) {
                AdGuardLogResult.Blocked -> R.string.adguard_log_rule_blocked_by
                AdGuardLogResult.Unblocked -> R.string.adguard_log_rule_unblocked_by
                AdGuardLogResult.Modified, AdGuardLogResult.Processed -> R.string.adguard_log_rule_modified_by
            },
        ),
        value = stringResource(R.string.adguard_logs_source_user_rule),
        valueColor = if (own.effect == AdGuardLogResult.Blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    Text(own.stored, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
    ownRuleNote(own)?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LogSheetButton(
        text = stringResource(R.string.adguard_user_rules_remove),
        icon = Icons.Outlined.DeleteOutline,
        enabled = !state.saving,
        busy = state.running == AdGuardLogRuleRunning.Remove,
        onClick = onRemove,
    )
}

@Composable
private fun ownRuleNote(own: AdGuardOwnRule): String? = listOfNotNull(
    own.domain?.takeIf { own.reach == AdGuardRuleReach.Parent }?.let { stringResource(R.string.adguard_log_rule_covers, it) },
    if (own.effect == AdGuardLogResult.Unblocked) stringResource(R.string.adguard_log_rule_allow_wins) else null,
).joinToString(" ").ifEmpty { null }

@Composable
private fun ActionButton(
    action: AdGuardLogRuleAction,
    name: String,
    serverName: String?,
    warning: AdGuardLogRuleWarning?,
    state: AdGuardLogRuleUiState,
    onClick: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val blocks = action == AdGuardLogRuleAction.Block
    LogSheetButton(
        text = stringResource(if (blocks) R.string.adguard_user_rules_type_block else R.string.adguard_user_rules_type_unblock),
        icon = if (blocks) Icons.Filled.Block else Icons.Filled.Check,
        enabled = !state.saving,
        busy = state.running == AdGuardLogRuleRunning.Act,
        colors = if (blocks) {
            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
        } else {
            ButtonDefaults.buttonColors()
        },
        onClick = onClick,
    )
    val rule = if (blocks) "||$name^" else "@@||$name^"
    Text(
        text = listOfNotNull(
            stringResource(R.string.adguard_log_rule_adds, rule, serverName.orEmpty()),
            warning?.takeUnless { blocks }?.let { stringResource(it.text()) },
        ).joinToString("\n"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

internal fun AdGuardLogRuleWarning.text(): Int = when (this) {
    AdGuardLogRuleWarning.Dangerous -> R.string.adguard_log_rule_warning_dangerous
    AdGuardLogRuleWarning.NewDomain -> R.string.adguard_log_rule_warning_new_domain
    AdGuardLogRuleWarning.Parental -> R.string.adguard_log_rule_warning_parental
    AdGuardLogRuleWarning.SafeSearch -> R.string.adguard_log_rule_warning_safe_search
    AdGuardLogRuleWarning.YouTube -> R.string.adguard_log_rule_warning_youtube
}

/** A full-width button of the details sheet, as in the NextDNS log's details; quiet unless it gets other [colors]. */
@Composable
internal fun LogSheetButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
    colors: ButtonColors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ),
) = Button(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    shape = RoundedCornerShape(12.dp),
    colors = colors,
) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
    } else {
        Icon(icon, contentDescription = null)
    }
    Spacer(Modifier.width(8.dp))
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
}

@Composable
private fun logRuleProblemText(problem: AdGuardLogRuleProblem): String = when (problem) {
    AdGuardLogRuleProblem.AlreadyThere -> stringResource(R.string.adguard_user_rules_error_duplicate)
    is AdGuardLogRuleProblem.Failed -> logRuleErrorText(problem.error)
}

@Composable
private fun logRuleErrorText(error: AdGuardSettingWriteError): String = adGuardSettingsNoticeText(AdGuardSettingsNotice.Failed(error))

/** The text of the message on the Logs tab, after the details closed. */
@Composable
internal fun logRuleMessageText(message: AdGuardLogRuleMessage): String = when (message) {
    is AdGuardLogRuleMessage.Failed -> logRuleErrorText(message.error)
    is AdGuardLogRuleMessage.Done -> stringResource(
        when (message.what) {
            AdGuardLogRuleDone.Blocked -> R.string.adguard_log_rule_done_blocked
            AdGuardLogRuleDone.Unblocked -> R.string.adguard_log_rule_done_unblocked
            AdGuardLogRuleDone.CustomAdded -> R.string.adguard_log_rule_done_custom
            AdGuardLogRuleDone.Removed -> R.string.adguard_log_rule_done_removed
            AdGuardLogRuleDone.Undone -> R.string.adguard_log_rule_done_undone
        },
    )
}

// --- Previews (not seen on a phone) ---

internal fun previewLogRuleState(row: AdGuardLogRow, rules: List<String> = emptyList(), rulesOn: Boolean = true) = AdGuardLogRuleUiState(
    row = row,
    rules = rules,
    rulesOn = rulesOn,
    options = adGuardLogRuleOptions(row.newest, rules, rulesOn),
    levels = listOf(row.newest.domain, "example"),
)

@Composable
private fun PreviewSections(vararg states: AdGuardLogRuleUiState) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(32.dp)) {
            states.forEach { AdGuardLogRuleSection(it, serverName = "Main", actions = AdGuardLogRuleActions()) }
        }
    }
}

private val previewProcessed = previewLogRows[0]
private val previewBlocked = previewLogRows[1]
private fun previewBlockedBy(source: AdGuardLogSource) =
    previewBlocked.copy(entries = previewBlocked.entries.map { it.copy(source = source, rule = null) })

@Preview(name = "Log rule · own rules · light", heightDp = 1100)
@Preview(name = "Log rule · own rules · dark", heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OwnRulesPreview() = PreviewSections(
    previewLogRuleState(previewProcessed, listOf("||www.example.com^")),
    previewLogRuleState(previewProcessed, listOf("||example.com^")),
    previewLogRuleState(previewProcessed, listOf("@@||example.com^")),
)

@Preview(name = "Log rule · no own rule · light", heightDp = 1100)
@Preview(name = "Log rule · no own rule · dark", heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NoOwnRulePreview() = PreviewSections(
    previewLogRuleState(previewProcessed),
    previewLogRuleState(previewBlockedBy(AdGuardLogSource.Security)),
    previewLogRuleState(previewBlockedBy(AdGuardLogSource.Adult)),
    previewLogRuleState(previewBlockedBy(AdGuardLogSource.UserRule)),
)

@Preview(name = "Log rule · loading, failed, off, saving · light", heightDp = 1100)
@Preview(name = "Log rule · loading, failed, off, saving · dark", heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StatesPreview() = PreviewSections(
    AdGuardLogRuleUiState(row = previewProcessed, error = AdGuardLoadError.Offline),
    previewLogRuleState(previewProcessed, rulesOn = false),
    previewLogRuleState(previewProcessed)
        .copy(problem = AdGuardLogRuleProblem.Failed(AdGuardSettingWriteError.LimitReached)),
)

@Preview(name = "Log rule · 200 % font", heightDp = 1400, fontScale = 2f)
@Composable
private fun LargeFontPreview() = PreviewSections(previewLogRuleState(previewProcessed, listOf("||example.com^")))
