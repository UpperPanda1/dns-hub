package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardPauseCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday
import org.rafee_m.dnshub.domain.adguard.adGuardWeek
import org.rafee_m.dnshub.domain.adguard.canAddPause
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.dialogs.TimePickerDialog
import org.rafee_m.dnshub.ui.components.dialogs.TimeSelectionButton
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPauseSubmit
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState

// Settings → Parental control → Pause schedule (screens design §7.9 as corrected 2026-12-19; plan
// 2026-12-19-adguard-parental, Task 5). As on the website: Monday … Sunday, each "No pauses" or its pauses with Edit and
// Remove, "Add pause" per day (hidden on an all-day day, disabled at 5). A pause is a time when Parental control is
// OFF (F8): the page never says "block". The rules live in `domain/adguard/AdGuardSchedule.kt`; every change goes to
// AdGuard as one write of the whole schedule, built from AdGuard's fresh copy.

/** Which dialog is open: adding on a day, or editing one of its pauses (named by value, never by position). */
private sealed interface PauseDialog {
    val day: AdGuardWeekday

    data class Add(override val day: AdGuardWeekday) : PauseDialog
    data class Edit(override val day: AdGuardWeekday, val pause: AdGuardPause) : PauseDialog
}

@Composable
fun AdGuardPauseScheduleScreen(onBack: () -> Unit, onTimezone: () -> Unit, onSignInAgain: (AccountId) -> Unit) {
    val viewModel = parentalViewModel()
    val state by viewModel.state.collectAsState()
    val accountSettings = adGuardAccountSettingsViewModel()
    val account by accountSettings.state.collectAsState()
    LaunchedEffect(accountSettings) { accountSettings.open() }
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(viewModel) { viewModel.open() }
    ParentalNoticeEffect(state, viewModel, snackbarHostState)
    ParentalQuestion(state, viewModel)

    // Plain `remember`, as the other AdGuard pages keep their dialogs (rotation keeps them while the composition lives).
    var dialog by remember { mutableStateOf<PauseDialog?>(null) }
    var removing by remember { mutableStateOf<Pair<AdGuardWeekday, AdGuardPause>?>(null) }

    AdGuardPauseScheduleContent(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onSignInAgain = { state.page.account?.id?.let(onSignInAgain) },
        onEnable = viewModel::enable,
        onAdd = { dialog = PauseDialog.Add(it) },
        onEdit = { day, pause -> dialog = PauseDialog.Edit(day, pause) },
        onRemove = { day, pause -> removing = day to pause },
        onOpenWebsite = {
            state.page.account?.profileId?.let { uriHandler.openUri(adGuardServerSettingsUrl("parental/schedule", it)) }
        },
        timezone = account.timezone?.label,
        onTimezone = onTimezone.takeIf { account.available },
        snackbarHostState = snackbarHostState,
    )

    val busy = state.busy
    dialog?.let { open ->
        val editing = (open as? PauseDialog.Edit)?.pause
        // A new dialog (another day or pause) starts from its own values.
        key(open) {
            PauseDialog(
                day = open.day,
                editing = editing,
                busy = busy,
                schedule = state.week,
                check = { start, end, allDay -> viewModel.checkPause(open.day, start, end, allDay, replacing = editing) },
                onSubmit = { start, end, allDay ->
                    if (editing == null) {
                        viewModel.addPause(open.day, start, end, allDay)
                    } else {
                        viewModel.editPause(open.day, editing, start, end, allDay)
                    }
                },
                onDismiss = { dialog = null },
            )
        }
    }
    removing?.let { (day, pause) ->
        DestructiveConfirmationDialog(
            title = stringResource(R.string.adguard_pause_remove_title),
            body = stringResource(R.string.adguard_pause_remove_text, dayName(day), pauseText(pause)),
            confirmLabel = stringResource(R.string.adguard_pause_remove),
            confirmEnabled = !busy,
            onConfirm = { if (viewModel.removePause(day, pause)) removing = null },
            onDismiss = { removing = null },
        )
    }
}

@Composable
fun AdGuardPauseScheduleContent(
    state: AdGuardParentalUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onEnable: () -> Unit,
    onAdd: (AdGuardWeekday) -> Unit,
    onEdit: (AdGuardWeekday, AdGuardPause) -> Unit,
    onRemove: (AdGuardWeekday, AdGuardPause) -> Unit,
    onOpenWebsite: () -> Unit,
    timezone: String? = null,
    onTimezone: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
) {
    val page = state.page
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_parental_schedule),
        description = parentalServerLine(page),
        refreshing = page.refreshing,
        onRefresh = onRefresh,
        snackbarHostState = snackbarHostState,
    ) {
        adGuardLoadStateItems(page, onRetry = onRefresh, onSignInAgain = onSignInAgain)
        if (page.gone) {
            item { AdGuardNoticeCard(stringResource(R.string.adguard_settings_server_gone), Icons.Filled.SearchOff) }
        }
        if (!page.loaded) return@SettingsScreenScaffold
        parentalOffNotice(state, onEnable)
        item(key = "description") {
            Text(
                // AdGuard's servers go by the account's time zone, not by the phone's (DNS answers, 2026-12-30).
                text = stringResource(R.string.adguard_parental_schedule_description) + ". " + stringResource(R.string.adguard_pause_clock),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
            )
        }
        if (onTimezone != null) {
            item(key = "timezone") {
                Column(Modifier.padding(bottom = 16.dp)) {
                    NavigationSettingRow(
                        title = stringResource(R.string.adguard_account_timezone),
                        description = timezone,
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onTimezone,
                    )
                }
            }
        }
        val week = state.week
        if (week == null) {
            // A day the app can't send back whole (AdGuard plan §0.13 K1): no edit here, the website can.
            item(key = "unknown") {
                AdGuardNoticeCard(
                    text = stringResource(R.string.adguard_pause_unknown),
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    actionLabel = stringResource(R.string.adguard_pause_open_website),
                    onAction = onOpenWebsite,
                )
            }
            return@SettingsScreenScaffold
        }
        val idle = !state.busy
        week.forEach { day ->
            item(key = "day-${day.day}") { DayGroup(day, idle, onAdd, onEdit, onRemove) }
        }
        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DayGroup(
    day: AdGuardScheduleDay,
    enabled: Boolean,
    onAdd: (AdGuardWeekday) -> Unit,
    onEdit: (AdGuardWeekday, AdGuardPause) -> Unit,
    onRemove: (AdGuardWeekday, AdGuardPause) -> Unit,
) {
    val name = dayName(day.day)
    val size = 1 + day.pauses.size
    val canAdd = canAddPause(day)
    Column(Modifier.padding(bottom = 12.dp)) {
        ResourceSettingRow(
            title = name,
            description = when {
                day.pauses.isEmpty() -> stringResource(R.string.adguard_pause_none)
                // At 5 the website disables "+" and says why; on an all-day day it hides it (nothing to add).
                !canAdd && day.pauses.none { it.isAllDay } -> stringResource(R.string.adguard_pause_limit)
                else -> null
            },
            position = segmentPosition(0, size),
            enabled = enabled,
            trailing = {
                if (day.pauses.none { it.isAllDay }) {
                    IconButton(onClick = { onAdd(day.day) }, enabled = enabled && canAdd) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.adguard_pause_add_for_day, name))
                    }
                }
            },
            alignment = Alignment.CenterVertically,
        )
        day.pauses.forEachIndexed { index, pause ->
            Spacer(Modifier.height(4.dp))
            val text = pauseText(pause)
            ResourceSettingRow(
                title = text,
                position = segmentPosition(index + 1, size),
                enabled = enabled,
                trailing = {
                    IconButton(onClick = { onRemove(day.day, pause) }, enabled = enabled) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.adguard_pause_remove_for, name, text),
                        )
                    }
                },
                alignment = Alignment.CenterVertically,
                onClick = { if (enabled) onEdit(day.day, pause) },
            )
        }
    }
}

/**
 * Add or edit one pause. Times come from ADNS's 24-hour picker; the message under them says what will be saved (a
 * pause into the next day) or why it can't be (overlap, a full day, End 00:00), worded as the website words it. Save
 * waits while another change runs (not `submitting`, which would also lock Cancel).
 */
@Composable
private fun PauseDialog(
    day: AdGuardWeekday,
    editing: AdGuardPause?,
    busy: Boolean,
    schedule: List<AdGuardScheduleDay>?,
    check: (AdGuardTimeOfDay, AdGuardTimeOfDay, Boolean) -> AdGuardPauseCheck?,
    onSubmit: (AdGuardTimeOfDay, AdGuardTimeOfDay, Boolean) -> AdGuardPauseSubmit,
    onDismiss: () -> Unit,
) {
    var start by remember { mutableStateOf(editing?.start) }
    var end by remember { mutableStateOf(editing?.end) }
    var allDay by remember { mutableStateOf(editing?.isAllDay == true) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // false: start, true: end
    var submitted by remember { mutableStateOf<AdGuardPauseCheck?>(null) }

    val shownStart = if (allDay) AdGuardTimeOfDay.MIDNIGHT else start
    val shownEnd = if (allDay) AdGuardTimeOfDay.LAST_MINUTE else end
    // [schedule] is a key too: a quiet refresh that changes the schedule must re-run the check (review, finding 3).
    val result = remember(shownStart, shownEnd, allDay, schedule) {
        if (shownStart != null && shownEnd != null) check(shownStart, shownEnd, allDay) else null
    }
    val message = (submitted ?: result)?.let { pauseCheckMessage(day, it) }

    FormDialog(
        title = stringResource(if (editing == null) R.string.adguard_pause_add else R.string.adguard_pause_edit),
        confirmLabel = stringResource(R.string.save),
        confirmEnabled = result is AdGuardPauseCheck.Ok && !busy,
        onConfirm = {
            if (shownStart != null && shownEnd != null) {
                when (val outcome = onSubmit(shownStart, shownEnd, allDay)) {
                    AdGuardPauseSubmit.Sent -> onDismiss()
                    AdGuardPauseSubmit.Busy -> Unit
                    is AdGuardPauseSubmit.Invalid -> submitted = outcome.check
                }
            }
        },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                text = dayName(day),
                style = MaterialTheme.typography.settingsLabel,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TimeSelectionButton(
                    label = stringResource(R.string.adguard_pause_start),
                    time = shownStart?.text,
                    enabled = !allDay,
                    onClick = { picking = false },
                )
                TimeSelectionButton(
                    label = stringResource(R.string.adguard_pause_end),
                    time = shownEnd?.text,
                    enabled = !allDay,
                    onClick = { picking = true },
                )
            }
            Spacer(Modifier.height(16.dp))
            // A custom checkbox row: the whole row toggles, announced as a checkbox (CLAUDE.md §9).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = allDay, role = Role.Checkbox, onValueChange = {
                        allDay = it
                        submitted = null
                    }),
            ) {
                Checkbox(checked = allDay, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(stringResource(R.string.adguard_pause_all_day), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.adguard_pause_all_day_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            message?.let { (text, isError) ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }

    picking?.let { isEnd ->
        key(isEnd) {
            val current = if (isEnd) end else start
            TimePickerDialog(
                title = stringResource(if (isEnd) R.string.adguard_pause_end else R.string.adguard_pause_start),
                initialHour = current?.hours ?: 0,
                initialMinute = current?.minutes ?: 0,
                confirmLabel = stringResource(R.string.save),
                dismissLabel = stringResource(R.string.adguard_cancel),
                onConfirm = { hour, minute ->
                    val picked = AdGuardTimeOfDay.of(hour, minute)
                    if (isEnd) end = picked else start = picked
                    submitted = null
                    picking = null
                },
                onDismiss = { picking = null },
            )
        }
    }
}

/** What the dialog says for a check: the text and whether it is an error (red) or a note (what will be saved). */
@Composable
private fun pauseCheckMessage(day: AdGuardWeekday, check: AdGuardPauseCheck): Pair<String, Boolean>? = when (check) {
    is AdGuardPauseCheck.Ok -> if (check.intoNextDay) {
        val (first, second) = check.pieces
        stringResource(R.string.adguard_pause_next_day_warning) + "\n" + stringResource(
            R.string.adguard_pause_next_day_format,
            dayName(first.first),
            first.second.start.text,
            dayName(second.first),
            second.second.end.text,
        ) to false
    } else {
        null
    }
    AdGuardPauseCheck.EndsAtMidnight -> stringResource(R.string.adguard_pause_ends_midnight) to true
    is AdGuardPauseCheck.DayFull ->
        if (check.day == day) {
            stringResource(R.string.adguard_pause_limit) to true
        } else {
            stringResource(R.string.adguard_pause_day_full, dayName(check.day)) to true
        }
    is AdGuardPauseCheck.Overlaps -> {
        val days = check.with.groupBy({ it.first }, { it.second }).map { (d, pauses) ->
            stringResource(R.string.adguard_pause_overlap_day, dayName(d), pauses.map { pauseText(it) }.joinToString(", "))
        }
        stringResource(R.string.adguard_pause_overlap, days.joinToString(", ")) to true
    }
}

/** "09:00 – 12:00", or "All day" for 00:00–23:59, as the website shows them. */
@Composable
private fun pauseText(pause: AdGuardPause): String =
    if (pause.isAllDay) {
        stringResource(R.string.adguard_pause_all_day)
    } else {
        stringResource(R.string.adguard_pause_range, pause.start.text, pause.end.text)
    }

@Composable
private fun dayName(day: AdGuardWeekday): String = stringResource(
    when (day) {
        AdGuardWeekday.MONDAY -> R.string.recreation_day_monday
        AdGuardWeekday.TUESDAY -> R.string.recreation_day_tuesday
        AdGuardWeekday.WEDNESDAY -> R.string.recreation_day_wednesday
        AdGuardWeekday.THURSDAY -> R.string.recreation_day_thursday
        AdGuardWeekday.FRIDAY -> R.string.recreation_day_friday
        AdGuardWeekday.SATURDAY -> R.string.recreation_day_saturday
        AdGuardWeekday.SUNDAY -> R.string.recreation_day_sunday
    },
)

// --- Previews (not seen on a phone; plan Task 5) ---

private fun t(h: Int, m: Int) = AdGuardTimeOfDay(h, m)

private fun previewSchedule(week: List<AdGuardScheduleDay>?, enabled: Boolean = true) = AdGuardParentalUiState(
    page = AdGuardSettingsPageUiState(
        account = previewParentalAccount,
        values = mapOf(AdGuardSettingRegistry.parentalEnabled.id to enabled),
        loaded = true,
    ),
    week = week,
)

private val previewWeek = adGuardWeek(
    listOf(
        AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause(t(0, 0), t(7, 0)), AdGuardPause(t(15, 0), t(17, 30)))),
        AdGuardScheduleDay(AdGuardWeekday.SATURDAY, listOf(AdGuardPause.ALL_DAY)),
        AdGuardScheduleDay(
            AdGuardWeekday.SUNDAY,
            listOf(
                AdGuardPause(t(8, 0), t(8, 30)), AdGuardPause(t(10, 0), t(10, 30)), AdGuardPause(t(12, 0), t(12, 30)),
                AdGuardPause(t(14, 0), t(14, 30)), AdGuardPause(t(22, 0), t(23, 59)),
            ),
        ),
    ),
)

@Composable
private fun PreviewSchedule(state: AdGuardParentalUiState) = AdnsTheme {
    AdGuardPauseScheduleContent(state, {}, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, {})
}

@Preview(name = "AdGuard pause schedule · light", showBackground = true, heightDp = 1500)
@Preview(name = "AdGuard pause schedule · dark", showBackground = true, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseSchedulePreview() = PreviewSchedule(previewSchedule(previewWeek))

@Preview(name = "AdGuard pause schedule · off · light", showBackground = true, heightDp = 1500)
@Preview(name = "AdGuard pause schedule · off · dark", showBackground = true, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseScheduleOffPreview() = PreviewSchedule(previewSchedule(previewWeek, enabled = false))

@Preview(name = "AdGuard pause schedule · unknown · light", showBackground = true)
@Preview(name = "AdGuard pause schedule · unknown · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseScheduleUnknownPreview() = PreviewSchedule(previewSchedule(null))

@Preview(name = "AdGuard pause schedule · 200% font", showBackground = true, heightDp = 2400, fontScale = 2f)
@Composable
private fun AdGuardPauseScheduleLargeFontPreview() = PreviewSchedule(previewSchedule(previewWeek))

@Composable
private fun PreviewDialog(editing: AdGuardPause?, check: AdGuardPauseCheck?) = AdnsTheme {
    PauseDialog(
        AdGuardWeekday.MONDAY,
        editing,
        busy = false,
        schedule = emptyList(),
        check = { _, _, _ -> check },
        onSubmit = { _, _, _ -> AdGuardPauseSubmit.Sent },
        onDismiss = {},
    )
}

@Preview(name = "AdGuard pause dialog · light", showBackground = true)
@Preview(name = "AdGuard pause dialog · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseDialogPreview() = PreviewDialog(
    AdGuardPause(t(15, 0), t(17, 30)),
    AdGuardPauseCheck.Ok(listOf(AdGuardWeekday.MONDAY to AdGuardPause(t(15, 0), t(17, 30)))),
)

@Preview(name = "AdGuard pause dialog · next day · light", showBackground = true)
@Preview(name = "AdGuard pause dialog · next day · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseDialogNextDayPreview() = PreviewDialog(
    AdGuardPause(t(22, 0), t(7, 0)),
    AdGuardPauseCheck.Ok(
        listOf(AdGuardWeekday.MONDAY to AdGuardPause(t(22, 0), t(23, 59)), AdGuardWeekday.TUESDAY to AdGuardPause(t(0, 0), t(7, 0))),
    ),
)

@Preview(name = "AdGuard pause dialog · overlap · light", showBackground = true)
@Preview(name = "AdGuard pause dialog · overlap · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardPauseDialogOverlapPreview() = PreviewDialog(
    AdGuardPause(t(9, 0), t(12, 0)),
    AdGuardPauseCheck.Overlaps(listOf(AdGuardWeekday.MONDAY to AdGuardPause(t(11, 0), t(13, 0)))),
)
