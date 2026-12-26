package org.rafee_m.dnshub.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** What a screen reader (TalkBack) is told about the app's rows and its main switch: the *semantics* of each node. */
class SettingRowSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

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
