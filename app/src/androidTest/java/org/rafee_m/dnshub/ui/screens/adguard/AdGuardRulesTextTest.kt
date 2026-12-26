package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode
import org.rafee_m.dnshub.domain.adguard.adGuardRuleLines
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardImportQuestion
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardRulesEditorState

/** The question before an import, and what the editor lets one save (Slice 8.5b). */
class AdGuardRulesTextTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun question(text: String, used: Long, asked: MutableList<AdGuardRuleImportMode>, editor: MutableList<AdGuardRuleImportMode>) =
        composeRule.setContent {
            MaterialTheme {
                AdGuardRulesImportDialog(
                    question = AdGuardImportQuestion(
                        adGuardRuleLines(text, freeComments = true),
                        current = listOf("||mine.example^"),
                        usage = AdGuardRulesUsage(AdGuardUsage(used, 100), servers = 1),
                    ),
                    busy = false,
                    error = null,
                    onImport = { asked += it },
                    onEditor = { editor += it },
                    onDismiss = {},
                )
            }
        }

    @Test
    fun addingIsTheAnswerUnlessTheOtherIsChosen() {
        val asked = mutableListOf<AdGuardRuleImportMode>()
        question("||new.example^", used = 1, asked, mutableListOf())

        composeRule.onNode(hasText("Add to my rules") and hasClickAction()).assertIsSelected()
        composeRule.onNode(hasText("Replace existing rules") and hasClickAction()).assertTextContains("deleted", substring = true).performClick()
        composeRule.onNodeWithText("Replace").performClick()

        assertEquals(listOf(AdGuardRuleImportMode.Replace), asked)
    }

    @Test
    fun tooManyRulesCanOnlyGoToTheEditor() {
        val editor = mutableListOf<AdGuardRuleImportMode>()
        question("||a.example^\n||b.example^", used = 99, mutableListOf(), editor)

        composeRule.onNodeWithText("Add").assertIsNotEnabled()
        composeRule.onNodeWithText("Open editor").performClick()

        assertEquals(listOf(AdGuardRuleImportMode.Add), editor)
    }

    private fun editor(text: String) = composeRule.setContent {
        MaterialTheme {
            AdGuardRulesEditorContent(
                editor = AdGuardRulesEditorState(text, revision = 1, base = emptyList(), check = adGuardRuleLines(text, freeComments = false)),
                usage = null,
                saving = false,
                onBack = {},
                onType = { _, _ -> },
                onSave = {},
                onImport = {},
                onExport = {},
            )
        }
    }

    @Test
    fun aLineThatCantBeStoredKeepsSaveWaitingAndIsNamed() {
        editor("||a.example^\n" + "x".repeat(1025))

        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        composeRule.onNodeWithText("line 2", substring = true).assertExists()
    }

    @Test
    fun theTextFieldHasAName() {
        editor("||a.example^")

        composeRule.onNodeWithText("Save").assertIsEnabled()
        composeRule.onNode(hasSetTextAction()).assertTextContains("||a.example^").assertTextContains("User rules editor")
    }
}
