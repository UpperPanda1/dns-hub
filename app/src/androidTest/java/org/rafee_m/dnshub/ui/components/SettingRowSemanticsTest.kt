package org.rafee_m.dnshub.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** What a screen reader (TalkBack) is told about the app's rows and its main switch: the *semantics* of each node. */
class SettingRowSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun row(title: String) = composeRule.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().config

    @Test
    fun rowThatOpensSomethingIsNoRadioButton() {
        composeRule.setContent {
            MaterialTheme { NavigationSettingRow(title = "Devices", onClick = {}) }
        }

        assertNull("no selected state", row("Devices").getOrNull(SemanticsProperties.Selected))
        assertNotEquals(Role.RadioButton, row("Devices").getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun rowOfAChoiceSaysWhetherItIsChosen() {
        composeRule.setContent {
            MaterialTheme {
                RadioSettingRow(title = "Dark", selected = true, radio = { on, click -> RadioButton(on, click) }, onClick = {})
            }
        }

        assertEquals(true, row("Dark").getOrNull(SemanticsProperties.Selected))
        assertEquals(Role.RadioButton, row("Dark").getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun mainSwitchHasANameARoleAndAState() {
        var toggled = 0
        composeRule.setContent {
            MaterialTheme { DnsSwitch(isEnabled = false, onToggle = { toggled++ }) }
        }

        val switch = composeRule.onNodeWithContentDescription("Private DNS")
        switch.assertIsOff()
        assertEquals(Role.Switch, switch.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
        switch.performClick()
        composeRule.runOnIdle { assertEquals(1, toggled) }
    }
}
