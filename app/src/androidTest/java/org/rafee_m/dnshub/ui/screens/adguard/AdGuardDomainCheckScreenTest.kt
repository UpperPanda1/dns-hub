package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardCheckWay
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainVerdict
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionPart
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDomainCheckUiState

/** User rules → Check a domain (plan 2026-12-27-adguard-check-domain, Task 3). */
class AdGuardDomainCheckScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val done = mutableListOf<String>()

    private fun show(state: AdGuardDomainCheckUiState) = rule.setContent {
        AdnsTheme {
            AdGuardDomainCheckContent(
                state = state,
                onBack = {},
                onRefresh = {},
                onSignInAgain = {},
                onChoose = { done += "device $it" },
                onType = { done += "typed '$it'" },
                onCheck = { done += "check" },
                onOpen = { done += "open $it" },
                onOpenDevices = { done += "devices" },
                onOpenWebsite = { done += "website" },
            )
        }
    }

    private fun button() = rule.onNode(hasText("Check") and hasClickAction())
    private fun reveal(text: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun theButtonWaitsForAName() {
        show(previewDomainCheck(typed = ""))
        button().assertIsNotEnabled()
    }

    @Test
    fun theButtonAndTheKeyboardBothCheck() {
        show(previewDomainCheck())
        button().assertIsEnabled().performClick()
        rule.onNodeWithText("ads.example.net").performImeAction()
        assertEquals(listOf("check", "check"), done)
    }

    @Test
    fun theFieldCanBeCleared() {
        show(previewDomainCheck())
        rule.onNodeWithContentDescription("Clear domain").performClick()
        assertEquals(listOf("typed ''"), done)
    }

    @Test
    fun anAnswerNamesTheListAndLeadsToIt() {
        show(previewDomainCheck(previewBlockedByList))
        reveal("Domain is blocked")
        rule.onNodeWithText("AdGuard DNS filter", substring = true).assertIsDisplayed()
        rule.onNodeWithText("||example.net^", substring = true).assertExists()
        reveal("This is where it’s set")
        rule.onNodeWithText("Blocklists").performClick()
        assertEquals(listOf("open ${AdGuardCheckWay.Blocklists}"), done)
    }

    @Test
    fun protectionThatIsOffIsNotCalledUnblocked() {
        show(previewDomainCheck(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Device)))
        reveal("Protection is off")
        reveal("Switch protection on here")
        rule.onNodeWithText("Switch protection on here").performClick()
        assertEquals(listOf("open ${AdGuardCheckWay.Device("d1")}"), done)
    }

    @Test
    fun nothingThatBlocksLeadsNowhere() {
        show(previewDomainCheck(AdGuardDomainVerdict.Answer(AdGuardDomainCheck(AdGuardLogResult.Processed))))
        reveal("Nothing on this server blocks it")
        rule.onNodeWithText("This is where it’s set").assertDoesNotExist()
    }

    @Test
    fun anotherDeviceIsChosenInADialog() {
        show(previewDomainCheck())
        rule.onNodeWithText("Pixel 9 · This phone").performClick()
        rule.onNodeWithText("Living room").performClick()
        rule.onNodeWithText("Select").performClick()
        assertEquals(listOf("device d2"), done)
    }

    @Test
    fun anAnswerBelowTheScreenIsScrolledTo() {
        var state by mutableStateOf(previewDomainCheck())
        rule.setContent {
            AdnsTheme {
                // As low as a phone held sideways: without scrolling the tap on "Check" would seem to do nothing.
                Box(Modifier.height(320.dp)) { AdGuardDomainCheckContent(state, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
            }
        }
        state = previewDomainCheck(previewBlockedByList)
        rule.waitForIdle()
        rule.onNodeWithText("Domain is blocked", substring = true).assertIsDisplayed()
    }

    @Test
    fun aServerWithoutDevicesLeadsToDevices() {
        show(previewDomainCheck(typed = "", devices = emptyList()))
        rule.onNodeWithText("Devices").performClick()
        assertEquals(listOf("devices"), done)
    }
}
