package com.example.basketballtracker

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.EventEditDialog
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class EventEditDialogTest {
    @get:Rule val compose = createComposeRule()
    private fun event(id: Long = 1, type: EventType = EventType.TWO_MADE, playerId: Long? = 1) = LiveEvent(
        id, 1, playerId, type = type, period = 1, clockSecRemaining = 300, createdAt = id,
        teamScoreAtEvent = 2, opponentScoreAtEvent = 0)
    private val players = listOf(PlayerEntity(id = 1, name = "First", number = 1), PlayerEntity(id = 2, name = "Second", number = 2))

    @Test fun shotCourtDerivesPointValueAndPreservesDraftAcrossRestorationAndCancelledDeletion() {
        var saved: List<EventEdit>? = null
        var deleting by mutableStateOf(false)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { BasketballTrackerTheme {
            EventEditDialog(listOf(event()), players, "Visitors", 600, true, false, null,
                onSave = { saved = it }, onDelete = { deleting = true }, onDismiss = {}, visible = !deleting)
        } }
        compose.onNodeWithText("Save changes").assertIsNotEnabled()
        compose.onNodeWithText("Event type").assertDoesNotExist()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithTag("edit-shot-court-1").performScrollTo().performTouchInput {
            click(Offset(width * .5f, height * .75f))
        }
        compose.onNodeWithText("3-point shot").assertExists()
        compose.onNodeWithText("Shot made").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("3-point shot").assertExists()
        compose.onNodeWithText("Delete event").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(deleting); deleting = false }
        compose.onNodeWithText("3-point shot").assertExists()
        val preview = compose.onNodeWithTag("event-edit-dialog").captureToImage().asAndroidBitmap()
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "shot-editor.png").outputStream().use {
            preview.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle {
            assertEquals(EventType.THREE_MADE, saved!!.single().type)
            assertEquals(1, saved!!.single().period)
            assertEquals(300, saved!!.single().clockSecRemaining)
            assertEquals(7.5f, saved!!.single().shotX!!, .1f)
            assertEquals(10.5f, saved!!.single().shotY!!, .1f)
        }
    }

    @Test fun opponentMissKeepsItsOutcomeAndTeamWhenMovingInsideTheArc() {
        var saved: List<EventEdit>? = null
        compose.setContent { BasketballTrackerTheme {
            EventEditDialog(listOf(event(type = EventType.OPP_THREE_MISS, playerId = null)), players,
                "Visitors", 600, true, false, null, onSave = { saved = it }, onDelete = {}, onDismiss = {})
        } }
        compose.onNodeWithText("Visitors").assertExists()
        compose.onNodeWithText("Shooter").assertDoesNotExist()
        compose.onNodeWithTag("edit-shot-court-1").performScrollTo().performTouchInput {
            click(Offset(width * .5f, height * .2f))
        }
        compose.onNodeWithText("2-point shot").assertExists()
        compose.onNodeWithText("Shot missed").assertExists()
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle { assertEquals(EventType.OPP_TWO_MISS, saved!!.single().type); assertNull(saved!!.single().playerId) }
    }

    @Test fun linkedBlocksAndReboundsOnlyOfferTheirPlayerControls() {
        var saved: List<EventEdit>? = null
        compose.setContent { BasketballTrackerTheme {
            EventEditDialog(listOf(event(type = EventType.BLK), event(2, EventType.REB_DEF)), players,
                "Visitors", 600, true, false, null, onSave = { saved = it }, onDelete = {}, onDismiss = {})
        } }
        compose.onNodeWithText("Blocked by").assertExists()
        compose.onNodeWithText("Rebounded by").assertExists()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithText("Event type").assertDoesNotExist()
        compose.onNodeWithContentDescription("Shot location court").assertDoesNotExist()
        compose.onAllNodesWithText("#1 First").onFirst().performClick()
        compose.onNodeWithText("#2 Second").performClick()
        compose.onAllNodesWithText("#1 First").onFirst().performScrollTo().performClick()
        compose.onAllNodesWithText("#2 Second").onLast().performClick()
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle {
            assertEquals(listOf(EventType.BLK, EventType.REB_DEF), saved!!.map { it.type })
            assertEquals(listOf(2L, 2L), saved!!.map { it.playerId })
        }
    }

    @Test fun linkedAssistCanChangePlayerOrBeRemovedWithoutChangingItsType() {
        var saved: List<EventEdit>? = null
        compose.setContent { BasketballTrackerTheme {
            EventEditDialog(listOf(event().copy(assistedByPlayerId = 2), event(2, EventType.AST, 2)),
                players, "Visitors", 600, true, false, null, onSave = { saved = it }, onDelete = {}, onDismiss = {})
        } }
        compose.onNodeWithText("#2 Second").performScrollTo().performClick()
        compose.onAllNodesWithText("#1 First").onLast().performClick()
        compose.onNodeWithText("Save changes").assertIsNotEnabled()
        compose.onNodeWithText("An assist needs a made basket and a different player.").assertExists()
        compose.onAllNodesWithText("#1 First").onLast().performScrollTo().performClick()
        compose.onNodeWithText("No assist").performClick()
        compose.onNodeWithText("Save changes").performClick()
        compose.runOnIdle {
            assertNull(saved!!.first().assistedByPlayerId)
            assertTrue(saved!!.last().removed)
            assertEquals(EventType.AST, saved!!.last().type)
        }
    }
}
