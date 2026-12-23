package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.adGuardLogPeriodEnd
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.TimePickerDialog
import org.rafee_m.dnshub.ui.components.segmentPosition

/**
 * The Filters sheet's Period page: the website's twelve shortcuts, or a start and an end of your own, each with date and time
 * (plan 2026-12-23-adguard-log-filters, Task 4). A shortcut and own dates replace each other. Start after end needs no
 * message: the two are swapped when the log is asked, as on the website.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdGuardLogPeriodPage(period: AdGuardLogPeriod?, onChange: (AdGuardLogPeriod?) -> Unit, onBack: () -> Unit) {
    val between = period as? AdGuardLogPeriod.Between
    val locale = LocalConfiguration.current.locales[0]
    var editing by remember { mutableStateOf<PeriodSide?>(null) }

    SheetList {
        item(key = "title") { PageTitle(stringResource(R.string.adguard_logs_period), onBack) }
        item(key = "shortcuts") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.selectableGroup().padding(start = 4.dp, end = 4.dp, bottom = 16.dp),
            ) {
                PeriodChip(stringResource(R.string.adguard_logs_period_any), period == null) { onChange(null) }
                AdGuardLogRange.entries.forEach { range ->
                    val choice = AdGuardLogPeriod.Last(range)
                    PeriodChip(rangeText(range), period == choice) { onChange(choice) }
                }
            }
        }
        item(key = "dates") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.adguard_logs_period_custom),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                )
                PeriodSide.entries.forEachIndexed { index, side ->
                    val millis = between?.of(side)
                    NavigationSettingRow(
                        title = stringResource(side.title),
                        description = millis?.let { shortDateTime(it, locale) } ?: stringResource(R.string.adguard_logs_date_open),
                        position = segmentPosition(index, 2),
                        trailing = {
                            if (millis != null) {
                                IconButton(onClick = { onChange(between.with(side, null)) }) {
                                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.adguard_logs_date_clear))
                                }
                            }
                        },
                        onClick = { editing = side },
                    )
                }
            }
        }
    }
    editing?.let { side ->
        DateTimeDialogs(
            title = stringResource(side.title),
            initialMillis = between?.of(side),
            isEnd = side == PeriodSide.End,
            onDone = {
                onChange(between.with(side, it))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

private enum class PeriodSide(val title: Int) { Start(R.string.adguard_logs_start), End(R.string.adguard_logs_end) }

private fun AdGuardLogPeriod.Between.of(side: PeriodSide): Long? = when (side) {
    PeriodSide.Start -> fromMillis
    PeriodSide.End -> toMillis
}

/** With one side changed; both sides open is any time. */
private fun AdGuardLogPeriod.Between?.with(side: PeriodSide, millis: Long?): AdGuardLogPeriod? {
    val before = this ?: AdGuardLogPeriod.Between(null, null)
    val after = when (side) {
        PeriodSide.Start -> before.copy(fromMillis = millis)
        PeriodSide.End -> before.copy(toMillis = millis)
    }
    return after.takeUnless { it.fromMillis == null && it.toMillis == null }
}

@Composable
private fun PeriodChip(text: String, chosen: Boolean, onClick: () -> Unit) = FilterChip(
    selected = chosen,
    onClick = onClick,
    label = { Text(text) },
    leadingIcon = if (chosen) {
        { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
    } else {
        null
    },
    modifier = Modifier.semantics { role = Role.RadioButton },
)

/**
 * First the day, then the time of day. Material's date picker counts in UTC midnights, whatever the phone's zone is, so the day is
 * turned into a `LocalDate` before the time and the zone are added.
 * https://developer.android.com/develop/ui/compose/components/datepickers
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeDialogs(title: String, initialMillis: Long?, isEnd: Boolean, onDone: (Long) -> Unit, onDismiss: () -> Unit) {
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val initial = remember { initialMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() } }
    var date by remember { mutableStateOf<LocalDate?>(null) }

    val chosen = date
    if (chosen == null) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (initial?.toLocalDate() ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = (today.year - 1)..today.year,
            // The website says "Enter today or an earlier date"; here a later one can't be chosen at all.
            selectableDates = remember {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean = !utcDate(utcTimeMillis).isAfter(today)
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(
                    onClick = { date = state.selectedDateMillis?.let(::utcDate) },
                    enabled = state.selectedDateMillis != null,
                ) { Text(stringResource(R.string.next)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.adguard_cancel)) } },
        ) {
            DatePicker(state = state)
        }
    } else {
        // Without a time chosen before: the whole day.
        val time = initial?.toLocalTime() ?: if (isEnd) LocalTime.of(23, 59) else LocalTime.MIDNIGHT
        TimePickerDialog(
            title = title,
            initialHour = time.hour,
            initialMinute = time.minute,
            confirmLabel = stringResource(R.string.adguard_logs_date_apply),
            dismissLabel = stringResource(R.string.adguard_cancel),
            onConfirm = { hour, minute -> onDone(adGuardLogPeriodEnd(chosen, LocalTime.of(hour, minute), zone, isEnd)) },
            onDismiss = onDismiss,
        )
    }
}

private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
