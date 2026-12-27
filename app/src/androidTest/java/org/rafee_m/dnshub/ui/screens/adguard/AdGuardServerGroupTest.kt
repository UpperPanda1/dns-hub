package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardOnOf
import org.rafee_m.dnshub.viewmodel.SettingsViewModel.Page
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerGroupUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState

/** The server's rows on the Settings tab: a row that opens a page, and beside it that page's switch, a stop of its own. */
class AdGuardServerGroupTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val account = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Main", signedIn = true, hasAdGuardWebApi = true)
    private val opened = mutableListOf<Page>()
    private val switched = mutableListOf<Pair<AdGuardBooleanSetting, Boolean>>()

    private fun show(state: AdGuardServerGroupUiState, shown: Account = account) = composeRule.setContent {
        MaterialTheme { AdGuardServerGroup(shown, state, onPage = opened::add, onSwitch = { setting, on -> switched += setting to on }) }
    }

    private fun known(saving: Boolean = false) = AdGuardServerGroupUiState(
        page = AdGuardSettingsPageUiState(
            values = AdGuardSettingRegistry.pageSwitches.associate { it.id to (it != AdGuardSettingRegistry.parentalEnabled) },
            saving = AdGuardSettingRegistry.securityEnabled.id.takeIf { saving },
        ),
        devices = 2,
        blocklists = AdGuardOnOf(1, 2),
        userRules = AdGuardOnOf(2, 3),
    )

    private fun row(title: String) = composeRule.onNode(hasText(title) and hasClickAction() and !isToggleable())
    private fun switch(name: String) = composeRule.onNode(hasContentDescription(name) and isToggleable())

    @Test
    fun theRowOpensAndTheSwitchSwitches() {
        show(known())
        row("Blocklists").performClick()
        assertEquals(listOf(Page.ADGUARD_BLOCKLISTS), opened)
        assertEquals("the row switches nothing", 0, switched.size)
        switch("Blocklists").assertIsOn().performClick()
        switch("Parental control").assertIsOff().performClick()
        assertEquals(listOf(AdGuardSettingRegistry.filterListsEnabled to false, AdGuardSettingRegistry.parentalEnabled to true), switched)
        assertEquals("the switch opens nothing", 1, opened.size)
    }

    @Test
    fun aScreenReaderHearsARowAndASwitch() {
        show(known())
        val row = row("Security").fetchSemanticsNode().config
        assertNull("no checkbox, no radio button", row.getOrNull(SemanticsProperties.ToggleableState))
        assertNull(row.getOrNull(SemanticsProperties.Selected))
        assertEquals(Role.Switch, switch("Security").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
        composeRule.onAllNodes(isToggleable()).assertCountEquals(5)
        // Three rows have no page switch: Server, Devices, Advanced.
        composeRule.onAllNodes(hasClickAction() and !isToggleable()).assertCountEquals(8)
        composeRule.onNode(hasText("Connected: 2")).assertExists()
        composeRule.onNode(hasText("Enabled: 1 of 2")).assertExists()
        composeRule.onNode(hasText("Enabled: 2 of 3")).assertExists()
    }

    @Test
    fun whileOneIsSavedTheSwitchesWaitAndTheRowsDoNot() {
        show(known(saving = true))
        switch("Access settings").assertIsNotEnabled()
        row("Access settings").performClick()
        assertEquals(listOf(Page.ADGUARD_ACCESS), opened)
    }

    @Test
    fun withoutAnAnswerThereAreRowsButNoSwitches() {
        show(AdGuardServerGroupUiState())
        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Enabled", substring = true)).assertCountEquals(0)
        row("User rules").performClick()
        assertEquals(listOf(Page.ADGUARD_USER_RULES), opened)
    }

    @Test
    fun withoutAServerThereIsOnlyTheRowThatChoosesOne() {
        show(AdGuardServerGroupUiState(), account.copy(profileId = null, profileName = null))
        composeRule.onAllNodes(SemanticsMatcher("clickable") { hasClickAction().matches(it) }).assertCountEquals(1)
        row("Server").performClick()
        assertEquals(listOf(Page.ADGUARD_SERVERS), opened)
    }
}
