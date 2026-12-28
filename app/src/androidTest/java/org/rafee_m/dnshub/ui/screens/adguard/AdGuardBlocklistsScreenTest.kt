package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardBlocklistsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardListForm

/** The Blocklists page with the account's own lists: what a tap does, and what each kind of sign-in is offered. */
class AdGuardBlocklistsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val log = mutableListOf<String>()
    private val password = Account(AccountId("a"), DnsService.ADGUARD, "me@example.com", "s1", "Main", signedIn = true, hasAdGuardWebApi = true)

    private fun own(id: Int, state: AdGuardCustomListState) = AdGuardBlocklist("custom_$id", "Mine $id", rulesCount = 40, customState = state)

    private val state = AdGuardBlocklistsUiState(
        account = password,
        masterEnabled = true,
        entries = listOf(AdGuardListEntry("dns", true), AdGuardListEntry("custom_1", true)),
        catalog = listOf(
            AdGuardBlocklist("dns", "AdGuard DNS filter", rulesCount = 200_000),
            own(1, AdGuardCustomListState.OverLimit),
            own(2, AdGuardCustomListState.Working),
        ),
        loaded = true,
        usage = AdGuardUsage(45, 100),
    )

    private fun show(shown: AdGuardBlocklistsUiState = state) = composeRule.setContent {
        MaterialTheme {
            AdGuardBlocklistsContent(
                state = shown,
                onBack = {},
                onRefresh = {},
                onSignInAgain = {},
                onMasterChange = { log += "master $it" },
                onListChange = { id, on -> log += "list $id $on" },
                onCustomChange = { id, on -> log += "own $id $on" },
                onAddCustom = { log += "add" },
                onUpdateCustom = { log += "update" },
                onDetails = { log += "details $it" },
                onManage = { log += "manage" },
                onOpenWebsite = { log += "website" },
            )
        }
    }

    private fun scrollTo(text: String) = composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun row(name: String) = composeRule.onNode(hasText(name) and hasClickAction() and !isToggleable())
    private fun switch(name: String) = composeRule.onNode(hasContentDescription(name) and isToggleable())

    @Test
    fun theRowOpensTheDetailsAndTheSwitchSwitches() {
        show()
        scrollTo("Mine 2")
        row("Mine 2").performClick()
        switch("Mine 2").assertIsOff().performClick()
        switch("Mine 1").assertIsOn().performClick()
        assertEquals(listOf("details custom_2", "own custom_2 true", "own custom_1 false"), log)
    }

    @Test
    fun aListThatDoesNothingSaysSo() {
        show()
        scrollTo("Mine 1")
        composeRule.onNode(hasText("Rule limit reached. Disabled lists: Mine 1")).assertExists()
        composeRule.onNode(hasText("Rules: 45 of 100")).assertExists()
        composeRule.onNode(hasText("the limit of allowed rules for your plan has been reached", substring = true)).assertExists()
    }

    @Test
    fun addingAndUpdatingNeedAPassword() {
        show()
        scrollTo("Update all")
        composeRule.onNodeWithText("Add custom blocklist").performClick()
        composeRule.onNodeWithText("Update all").performClick()
        assertEquals(listOf("add", "update"), log)
    }

    @Test
    fun anApiKeyIsLedToTheWebsite() {
        show(state.copy(account = password.copy(hasAdGuardWebApi = false)))
        scrollTo("Add custom blocklist")
        composeRule.onNodeWithText("Add custom blocklist").performClick()
        assertEquals(listOf("website"), log)
        composeRule.onNodeWithText("Update all").assertDoesNotExist()
        switch("Mine 2").assertExists()
    }

    private fun dialog(form: AdGuardListForm) = composeRule.setContent {
        MaterialTheme {
            AdGuardCustomListDialog(
                form, AdGuardUsage(5, 100),
                AdGuardListFormActions(onPreview = { log += "next" }, onAdd = { log += "add" }, onBack = { log += "back" }, onClose = { log += "close" }),
            )
        }
    }

    @Test
    fun nextNeedsANameAndAnAddress() {
        dialog(AdGuardListForm(name = "Mine"))
        composeRule.onNodeWithText("Next").assertIsNotEnabled()
        composeRule.onNodeWithText("Your plan has room for 95 more", substring = true).performScrollTo().assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("Password")).assertDoesNotExist()
    }

    @Test
    fun whatIsWrongWithTheAddressIsSaidThere() {
        dialog(AdGuardListForm("Mine", "https://example.org/x.txt", withLogin = true, problem = AdGuardListProblem.NoAccess))
        composeRule.onNodeWithText("Next").assertIsEnabled().performClick()
        composeRule.onNodeWithText("Can’t access the blocklist", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNode(hasSetTextAction() and hasText("Password")).assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("next", "close"), log)
    }

    @Test
    fun aWebPageCanBeSeenButNotAdded() {
        dialog(AdGuardListForm("Mine", "https://example.org/", preview = AdGuardListPreview("<html>", AdGuardListProblem.NotText)))
        composeRule.onNodeWithText("<html>").assertExists()
        composeRule.onNodeWithText("Add").assertIsNotEnabled()
        composeRule.onNodeWithText("Back").performClick()
        assertEquals(listOf("back"), log)
    }

    @Test
    fun theExceptionIsTickedFromTheStart() {
        val answers = mutableListOf<Boolean>()
        composeRule.setContent { MaterialTheme { AdGuardOwnListDialog(AdGuardExceptionOffer.Offered, onConfirm = { answers += it }, onDismiss = {}) } }
        composeRule.onNode(isToggleable()).assertIsOn()
        composeRule.onNodeWithText("Switch on").performClick()
        composeRule.onNode(isToggleable()).performClick().assertIsOff()
        composeRule.onNodeWithText("Switch on").performClick()
        assertEquals(listOf(true, false), answers)
    }

    @Test
    fun withUserRulesOffNoExceptionIsOffered() {
        val answers = mutableListOf<Boolean>()
        composeRule.setContent { MaterialTheme { AdGuardOwnListDialog(AdGuardExceptionOffer.RulesOff, onConfirm = { answers += it }, onDismiss = {}) } }
        composeRule.onNode(isToggleable()).assertDoesNotExist()
        composeRule.onNode(hasText("User rules are off", substring = true)).assertExists()
        composeRule.onNodeWithText("Switch on").performClick()
        assertEquals(listOf(false), answers)
    }
}
