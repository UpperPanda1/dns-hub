package org.rafee_m.dnshub.ui.components.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.ui.motion.StillDialogWindow

@Composable
fun BaseDialog(
    title: String,
    confirmLabel: String,
    destructive: Boolean,
    modifier: Modifier = Modifier,
    body: String? = null,
    submitting: Boolean = false,
    confirmEnabled: Boolean = true,
    errorMessage: String? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    properties: DialogProperties = DialogProperties(),
    /** Another word for "Cancel", e.g. "Back" in the second step of a dialog; [onDismiss] then goes there, for a tap outside too. */
    dismissLabel: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {


    AlertDialog(
        onDismissRequest = {
            if (!submitting) onDismiss()
        },
        modifier = modifier.sameWidthInEveryPass(),
        properties = properties,
        containerColor = backgroundColor,
        title = {
            StillDialogWindow()
            Text(title)
        },
        text = if (body != null || content != null) {
            {
                // AlertDialog cuts off what doesn't fit; with a large font that is the end of a long text. A dialog with
                // its own content scrolls that itself (one scrolling column inside another isn't allowed).
                Column(if (content == null) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
                    body?.let { Text(it) }
                    errorMessage?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    content?.let { it() }
                }
            }
        } else null,
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !submitting && confirmEnabled,
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Box(
                    contentAlignment = Alignment.Center
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                    }
                    Text(
                        text = confirmLabel,
                        color = if (submitting) Color.Transparent else Color.Unspecified
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(dismissLabel ?: Locales.getString("global", "cancel"))
            }
        },
    )
}

/**
 * Measures the dialog with the full width of its window each time.
 *
 * Android finds a dialog window's size by measuring its content twice for every new layout: first with 320 dp, then with
 * the width the window really gets. A text field label that is longer than fits into 320 dp (a large font, or a long
 * translation) comes out with another size each time, the text field remembers the new size as state, and a changed state
 * asks for a new layout: the dialog kept measuring on every frame for as long as it was open. With one width there is
 * one size, so it comes to rest. What is shown is the last pass, as before.
 */
@Composable
private fun Modifier.sameWidthInEveryPass(): Modifier {
    // Not a Compose state on purpose: writing it must not ask for another layout. Rotating the phone starts it afresh.
    val widest = remember(LocalConfiguration.current) { intArrayOf(0) }
    return layout { measurable, constraints ->
        if (constraints.hasBoundedWidth) widest[0] = maxOf(widest[0], constraints.maxWidth)
        val dialog = measurable.measure(
            if (constraints.hasBoundedWidth) constraints.copy(maxWidth = widest[0]) else constraints,
        )
        layout(dialog.width, dialog.height) { dialog.place(0, 0) }
    }
}

@Composable
fun InformationDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = BaseDialog(
    title = title,
    body = body,
    confirmLabel = confirmLabel,
    destructive = false,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

@Composable
fun ConfirmationDialog(
    title: String,
    body: String? = null,
    confirmLabel: String,
    submitting: Boolean = false,
    confirmEnabled: Boolean = true,
    errorMessage: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = BaseDialog(
    title = title,
    body = body,
    confirmLabel = confirmLabel,
    destructive = false,
    submitting = submitting,
    confirmEnabled = confirmEnabled,
    errorMessage = errorMessage,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

@Composable
fun DestructiveConfirmationDialog(
    title: String,
    body: String? = null,
    confirmLabel: String,
    submitting: Boolean = false,
    confirmEnabled: Boolean = true,
    errorMessage: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = BaseDialog(
    title = title,
    body = body,
    confirmLabel = confirmLabel,
    destructive = true,
    submitting = submitting,
    confirmEnabled = confirmEnabled,
    errorMessage = errorMessage,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

@Composable
fun FormDialog(
    title: String,
    confirmLabel: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    submitting: Boolean = false,
    confirmEnabled: Boolean = true,
    errorMessage: String? = null,
    properties: DialogProperties = DialogProperties(),
    dismissLabel: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = BaseDialog(
    title = title,
    body = body,
    confirmLabel = confirmLabel,
    destructive = false,
    submitting = submitting,
    confirmEnabled = confirmEnabled,
    errorMessage = errorMessage,
    modifier = modifier,
    properties = properties,
    dismissLabel = dismissLabel,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    content = content,
)
