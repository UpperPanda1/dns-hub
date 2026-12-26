package org.rafee_m.dnshub.ui.components

import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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

    /** One stop for the finger: the row is the switch, and the drawn switch in it isn't a second one without a name. */
    @Test
    fun rowWithASwitchIsOneSwitch() {
        val asked = mutableListOf<Boolean>()
        composeRule.setContent {
            MaterialTheme {
                ToggleSettingRow(
                    title = "Safe search",
                    checked = true,
                    toggle = { on, change -> Switch(checked = on, onCheckedChange = change) },
                    onCheckedChange = { asked += it },
                )
            }
        }

        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        assertEquals(Role.Switch, row("Safe search").getOrNull(SemanticsProperties.Role))
        assertEquals(ToggleableState.On, row("Safe search").getOrNull(SemanticsProperties.ToggleableState))
        assertNull("a switch is on or off, not selected", row("Safe search").getOrNull(SemanticsProperties.Selected))
        composeRule.onNode(hasText("Safe search") and hasClickAction()).performClick()
        composeRule.runOnIdle { assertEquals(listOf(false), asked) }
    }

    @Test
    fun switchedOffRowCannotBeToggled() {
        var asked = 0
        composeRule.setContent {
            MaterialTheme {
                ToggleSettingRow(
                    title = "Safe search",
                    checked = false,
                    enabled = false,
                    toggle = { on, change -> Switch(checked = on, onCheckedChange = change) },
                    onCheckedChange = { asked++ },
                )
            }
        }

        val row = composeRule.onNode(hasText("Safe search") and hasClickAction())
        row.assertIsNotEnabled()
        row.assertIsOff()
        row.performClick()
        composeRule.runOnIdle { assertEquals(0, asked) }
    }

    @Test
    fun rowOfAListToTickIsACheckbox() {
        composeRule.setContent {
            MaterialTheme {
                ResourceSettingRow(
                    title = "AdGuard filter",
                    checked = true,
                    checkedRole = Role.Checkbox,
                    trailing = { Checkbox(checked = true, onCheckedChange = {}) },
                )
            }
        }

        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        assertEquals(Role.Checkbox, row("AdGuard filter").getOrNull(SemanticsProperties.Role))
        assertEquals(ToggleableState.On, row("AdGuard filter").getOrNull(SemanticsProperties.ToggleableState))
    }

    /** The colour of a chosen row where nothing is chosen, as on this phone's row in Devices, says nothing. */
    @Test
    fun highlightedRowIsNoChoice() {
        composeRule.setContent {
            MaterialTheme { ResourceSettingRow(title = "Pixel 9", highlighted = true) }
        }

        assertNull(row("Pixel 9").getOrNull(SemanticsProperties.Selected))
        assertNull(row("Pixel 9").getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun rowThatUnfoldsSaysSo() {
        var tapped = 0
        composeRule.setContent {
            MaterialTheme { ExpandableResourceSettingRow(title = "Monday", expanded = false, onClick = { tapped++ }) }
        }

        assertNull(row("Monday").getOrNull(SemanticsProperties.Selected))
        assertNull(row("Monday").getOrNull(SemanticsActions.Collapse))
        composeRule.onNode(hasText("Monday") and hasClickAction()).performSemanticsAction(SemanticsActions.Expand)
        composeRule.runOnIdle { assertEquals(1, tapped) }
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
