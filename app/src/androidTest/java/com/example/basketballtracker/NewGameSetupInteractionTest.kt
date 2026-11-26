package com.example.basketballtracker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.newgame.ui.NewGameDraft
import com.example.basketballtracker.features.newgame.ui.NewGameSetupContent
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NewGameSetupInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }

    private var focusManager: androidx.compose.ui.focus.FocusManager? = null
    private var keyboard: androidx.compose.ui.platform.SoftwareKeyboardController? = null

    @Composable
    private fun ObserveInput() {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val input = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        SideEffect { focusManager = focus; keyboard = input }
    }

    private fun hideKeyboard() {
        compose.runOnIdle { focusManager?.clearFocus(force = true); keyboard?.hide() }
        compose.waitForIdle()
    }

    private fun rosterNode(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        if (text != "Search name or jersey number") hideKeyboard()
        compose.onNodeWithTag("setup-roster").performScrollToNode(hasText(text, substring = substring))
        val node = compose.onNodeWithText(text, substring = substring)
        compose.waitUntil(5000) { runCatching { node.assertIsDisplayed(); true }.getOrDefault(false) }
        return node
    }

    private fun playerRow(id: Int, starters: Boolean = true): SemanticsNodeInteraction {
        hideKeyboard()
        val tag = "${if (starters) "starter" else "roster"}-player-$id"
        compose.onNodeWithTag(if (starters) "setup-starters" else "setup-roster")
            .performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }

    private fun selectStarters() { (1..5).forEach { playerRow(it).performClick() } }

    @Test fun searchBulkSelectionAndBackPreserveSetup() {
        var submitted: NewGameDraft? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            BasketballTrackerTheme { ObserveInput();
                Box(Modifier.width(390.dp)) {
                    NewGameSetupContent(players, onBack = {}, onSubmit = { submitted = it })
                }
            }
        }
        compose.onNodeWithText("Continue to roster").assertIsNotEnabled()
        compose.onNodeWithText("Opponent").performTextInput("Falcons")
        compose.onNodeWithText("Continue to roster").performClick()
        compose.onNodeWithText("Continue to starters").assertIsNotEnabled()
        rosterNode("Search name or jersey number").performTextInput("#2")
        rosterNode("Select all").performClick()
        compose.onNodeWithText("Continue to starters").assertIsEnabled()
        compose.onNodeWithText("Back to details").performClick()
        compose.onNodeWithText("Falcons").assertExists()
        compose.onNodeWithText("Continue to roster").performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        compose.onNodeWithText("STEP 3 OF 3").assertExists()
        compose.onNodeWithText("Selected 0 of 5").assertExists()
        compose.onNodeWithText("Start game").assertIsNotEnabled()
        selectStarters()
        playerRow(6).assertIsNotEnabled().assertIsOff().performClick()
        compose.onNodeWithText("Selected 5 of 5").assertExists()
        playerRow(5).performClick().assertIsOff()
        compose.onNodeWithText("Start game").assertIsNotEnabled()
        playerRow(6).assertIsEnabled().performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Selected 5 of 5").assertExists()
        compose.onNodeWithText("Start game").performClick()
        assertEquals("Falcons", submitted?.opponent)
        assertEquals(6, submitted?.playerIds?.size)
        assertEquals(listOf(1L, 2L, 3L, 4L, 6L), submitted?.starterIds)
        compose.onNodeWithText("Back to roster").performClick()
        rosterNode("Search name or jersey number").assertTextContains("#2")
        rosterNode("Search name or jersey number").performTextClearance()
        playerRow(2, starters = false).performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        compose.onNodeWithTag("starter-player-2").assertDoesNotExist()
        compose.onNodeWithText("Selected 4 of 5").assertExists()
        compose.onNodeWithText("Start game").assertIsNotEnabled()
        compose.onNodeWithText("Back to roster").performClick()
        playerRow(2, starters = false).performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        playerRow(2).assertIsOff()
        compose.onNodeWithText("Selected 4 of 5").assertExists()
        compose.onNodeWithText("Back to roster").performClick()
        rosterNode("Clear selection").performClick()
        compose.onNodeWithText("Continue to starters").assertIsNotEnabled()
        rosterNode("Select all").performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        compose.onNodeWithText("Selected 0 of 5").assertExists()
    }

    @Test fun playoffRequiresPositiveGameNumber() {
        compose.setContent { BasketballTrackerTheme { ObserveInput(); NewGameSetupContent(players, onBack = {}, onSubmit = {}) } }
        compose.onNodeWithText("Opponent").performTextInput("Eagles")
        compose.onNodeWithText("Opponent").performImeAction()
        compose.onNodeWithTag("setup-details").performScrollToNode(hasTestTag("choice-Playoff"))
        compose.onNodeWithTag("choice-Playoff").performClick()
        compose.onNodeWithTag("setup-details").performScrollToNode(hasText("Game number"))
        compose.onNodeWithText("Game number").performTextReplacement("0")
        compose.onNodeWithText("Continue to roster").assertIsNotEnabled()
        compose.onNodeWithText("Game number").performTextReplacement("2")
        compose.onNodeWithText("Continue to roster").assertIsEnabled()
    }

    @Test fun savingBlocksRepeatSubmissionAndFailureKeepsSelection() {
        var saving by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        var submissions = 0
        compose.setContent { BasketballTrackerTheme { ObserveInput();
            NewGameSetupContent(players, saving = saving, error = error, onBack = {}, onSubmit = { submissions++; saving = true })
        } }
        compose.onNodeWithText("Opponent").performTextInput("Eagles")
        compose.onNodeWithText("Opponent").performImeAction()
        compose.onNodeWithText("Continue to roster").performClick()
        rosterNode("Select all").performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        selectStarters()
        compose.onNodeWithText("Start game").performClick()
        compose.onNodeWithText("Starting game\u2026").assertIsNotEnabled().performClick()
        compose.onNodeWithText("Back to roster").assertIsNotEnabled()
        playerRow(1).assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(1, submissions); saving = false; error = "Save failed" }
        compose.onNodeWithText("Save failed").assertIsDisplayed()
        compose.onNodeWithText("Selected 5 of 5").assertExists()
        compose.onNodeWithText("Retry start game").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2, submissions) }
    }

    @Test fun unavailableStarterInvalidatesStartAndDoesNotReturnSelected() {
        var roster by mutableStateOf<List<PlayerEntity>?>(players)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { BasketballTrackerTheme { ObserveInput();
            NewGameSetupContent(roster, onBack = {}, onSubmit = {})
        } }
        compose.onNodeWithText("Opponent").performTextInput("Eagles")
        compose.onNodeWithText("Continue to roster").performClick()
        rosterNode("Select all").performClick()
        compose.onNodeWithText("Continue to starters").performClick()
        selectStarters()
        // The player source may reload during activity recreation.
        compose.runOnIdle { roster = null }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Start game").assertIsNotEnabled()
        compose.runOnIdle { roster = players }
        compose.onNodeWithText("Selected 5 of 5").assertExists()
        compose.runOnIdle { roster = players.map { if (it.id == 1L) it.copy(isDeleted = true) else it } }
        compose.onNodeWithText("Selected 4 of 5").assertExists()
        compose.onNodeWithText("Start game").assertIsNotEnabled()
        compose.runOnIdle { roster = players }
        compose.onNodeWithTag("starter-player-1").assertDoesNotExist()
        compose.onNodeWithText("Selected 4 of 5").assertExists()
    }

    @Test fun loadingEmptyAndSearchEmptyAreDistinct() {
        var roster by mutableStateOf<List<PlayerEntity>?>(null)
        compose.setContent { BasketballTrackerTheme { ObserveInput(); NewGameSetupContent(roster, onBack = {}, onSubmit = {}) } }
        compose.onNodeWithText("Opponent").performTextInput("Eagles")
        compose.onNodeWithText("Opponent").performImeAction()
        compose.onNodeWithText("Continue to roster").performClick()
        rosterNode("Loading players\u2026").assertIsDisplayed()
        compose.runOnIdle { roster = emptyList() }
        rosterNode("No players yet.", substring = true).assertIsDisplayed()
        compose.runOnIdle { roster = players }
        rosterNode("Search name or jersey number").performTextInput("missing")
        hideKeyboard()
        compose.onNodeWithTag("setup-roster").performScrollToNode(hasText("No players match your search."))
        compose.onNodeWithText("No players match your search.").assertIsDisplayed()
    }
}
