package org.rafee_m.dnshub.ui.components.dialogs

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import org.junit.Rule
import org.junit.Test

/**
 * With a large font, a dialog with a long field label asked for a new layout on every frame for as long as it was open
 * (found 2026-12-26; why: `sameWidthInEveryPass` in BaseDialog.kt). The test rule waits until the screen has nothing
 * left to do before it looks at it, so such a dialog fails here with "Compose did not get idle".
 */
class FormDialogLargeFontTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dialogWithALongLabelComesToRest() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MaterialTheme {
                    FormDialog(title = "Add user rule", confirmLabel = "Add", onConfirm = {}, onDismiss = {}) {
                        OutlinedTextField(
                            value = "",
                            onValueChange = {},
                            singleLine = true,
                            label = { Text("Domain name or IP address") },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Domain name or IP address").assertExists()
    }
}
