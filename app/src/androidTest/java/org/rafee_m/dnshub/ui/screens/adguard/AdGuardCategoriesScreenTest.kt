package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalRisky
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardParentalUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState
import org.rafee_m.dnshub.viewmodel.adguard.parentalCategoryRows

/** The Categories page: one switch per category, and a way out when AdGuard doesn't show them. */
class AdGuardCategoriesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val changed = mutableListOf<Pair<String, Boolean>>()
    private var website = 0

    private val state = AdGuardParentalUiState(
        page = AdGuardSettingsPageUiState(
            account = previewParentalAccount.copy(hasAdGuardWebApi = true),
            values = mapOf(AdGuardSettingRegistry.parentalEnabled.id to true),
            loaded = true,
        ),
        categories = parentalCategoryRows(listOf(AdGuardListEntry("news", true), AdGuardListEntry("software", false))),
    )

    private fun show(state: AdGuardParentalUiState, query: String = "") = composeRule.setContent {
        MaterialTheme {
            AdGuardCategoriesContent(state, query, {}, {}, {}, {}, {}, { id, on -> changed += id to on }, { website++ })
        }
    }

    private fun row(name: String) = composeRule.onNode(hasText(name) and isToggleable())

    @Test
    fun aRowIsOneSwitchWithTheCategorysName() {
        show(state)
        row("News media").assertIsOn().performClick()
        row("Software").assertIsOff().performClick()
        assertEquals(listOf("news" to false, "software" to true), changed)
        assertEquals(Role.Switch, row("Software").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun theOthersWaitWhileOneIsLookedAt() {
        show(state.copy(looking = AdGuardParentalRisky.Block("software")))
        row("News media").assertIsNotEnabled()
        row("Software").assertIsNotEnabled()
    }

    @Test
    fun theSearchFindsTheNameShown() {
        show(state, query = "media")
        row("News media").assertExists()
        row("Software").assertDoesNotExist()
    }

    private fun leadsToDating(enabled: Boolean) {
        val all = parentalCategoryRows(AdGuardParentalCategory.entries.map { AdGuardListEntry(it.apiValue, false) })
        val shown = state.copy(page = state.page.copy(values = mapOf(AdGuardSettingRegistry.parentalEnabled.id to enabled)), categories = all)
        var scrolled = 0
        composeRule.setContent {
            MaterialTheme {
                AdGuardCategoriesContent(shown, "", {}, {}, {}, {}, {}, { _, _ -> }, {}, scrollTo = "dating", onScrolled = { scrolled++ })
            }
        }
        row("Dating").assertIsDisplayed()
        // The row above it is out of sight: the list starts at the category, whatever stands over the rows.
        row("Communication").assertIsNotDisplayed()
        assertEquals(1, scrolled)
    }

    @Test
    fun itScrollsOnceAndNotAgainWhileTheUserSearches() {
        val all = parentalCategoryRows(AdGuardParentalCategory.entries.map { AdGuardListEntry(it.apiValue, false) })
        var query by mutableStateOf("")
        var scrolled = 0
        composeRule.setContent {
            MaterialTheme {
                AdGuardCategoriesContent(state.copy(categories = all), query, {}, {}, {}, {}, {}, { _, _ -> }, {}, scrollTo = "dating", onScrolled = { scrolled++ })
            }
        }
        composeRule.waitForIdle()
        // The row stands elsewhere among the rows found.
        query = "da"
        composeRule.waitForIdle()
        assertEquals(1, scrolled)
    }

    @Test
    fun theLogLeadsToItsCategory() = leadsToDating(enabled = true)

    @Test
    fun theLogLeadsToItsCategoryBelowTheNoticeToo() = leadsToDating(enabled = false)

    @Test
    fun withoutTheListTheWebsiteIsOffered() {
        show(state.copy(categories = null))
        composeRule.onNode(isToggleable()).assertDoesNotExist()
        composeRule.onNode(hasText("Open website") and hasClickAction()).performClick()
        assertEquals(1, website)
    }
}
