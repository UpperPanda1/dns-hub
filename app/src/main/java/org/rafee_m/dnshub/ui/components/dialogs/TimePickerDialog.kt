package org.rafee_m.dnshub.ui.components.dialogs

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.ui.motion.StillDialogWindow
import org.rafee_m.dnshub.ui.theme.AdnsTheme

// ADNS's time picking from the NextDNS Recreation time screen, moved here unchanged so the AdGuard pause schedule
// uses the same controls (plan 2026-12-19-adguard-parental, Task 2; D4: ADNS's look is the standard). The only change:
// the button labels are parameters, because ADNS took them from NextDNS's own string catalog (`Locales`), which AdGuard
// screens must not use (CLAUDE.md §9, D6/D15).

/**
 * A dialog with Material 3's [TimePicker] (24-hour clock, as ADNS uses it). [onConfirm] gets hour (0–23) and minute
 * (0–59). The picker's state is `remember`ed inside, so it starts at [initialHour]:[initialMinute] each time the dialog
 * opens (https://developer.android.com/develop/ui/compose/components/time-pickers).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(initialHour, initialMinute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        },
        title = {
            StillDialogWindow()
            Text(title)
        },
        text = {
            TimePicker(state = state)
        },
    )
}

/** A labelled button showing a time ("09:30", or "--:--" when none is set yet) that opens a [TimePickerDialog]. */
@Composable
fun TimeSelectionButton(
    label: String,
    time: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.textButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
            modifier = Modifier.height(56.dp),
        ) {
            Text(
                text = time?.takeIf { it.isNotBlank() } ?: "--:--",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Preview(name = "Time selection · light", showBackground = true)
@Preview(name = "Time selection · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimeSelectionButtonPreview() = AdnsTheme {
    TimeSelectionButton(label = "Start time", time = "09:30", enabled = true, onClick = {})
}

@Preview(name = "Time picker dialog · light", showBackground = true)
@Preview(name = "Time picker dialog · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimePickerDialogPreview() = AdnsTheme {
    TimePickerDialog(
        title = "Start time",
        initialHour = 21,
        initialMinute = 0,
        confirmLabel = "Save",
        dismissLabel = "Cancel",
        onConfirm = { _, _ -> },
        onDismiss = {},
    )
}
