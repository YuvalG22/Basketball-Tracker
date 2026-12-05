package com.example.basketballtracker

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.ui.panels.PlayByPlayPanel
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PlayByPlayStatusTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allRowsIncludingPeriodMarkersHaveEditAndLiveSyncStatus() {
        var status by mutableStateOf("PENDING")
        var enabled by mutableStateOf(false)
        var selected: Long? = null
        fun event(id: Long, type: EventType, sync: String) = LiveEvent(id, 1, null, type = type,
            period = 1, clockSecRemaining = 600, createdAt = id,
            teamScoreAtEvent = null, opponentScoreAtEvent = null, syncStatus = sync)
        compose.setContent { BasketballTrackerTheme {
            PlayByPlayPanel("Visitors", listOf(event(1, EventType.PERIOD_START, "SYNCED"),
                event(2, EventType.OPP_PF, status)), emptyMap(), true, { selected = it },
                Modifier.fillMaxSize(), editingEnabled = enabled)
        } }
        compose.onNodeWithContentDescription("Edit event 1").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Edit event 2").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Not synced to cloud").assertExists()
        compose.onNodeWithContentDescription("Synced to cloud").assertExists()
        compose.runOnIdle { status = "UPLOADING"; enabled = true }
        compose.onNodeWithContentDescription("Not synced to cloud").assertExists()
        compose.onAllNodes(hasContentDescription("Delete event 1")).assertCountEquals(0)
        compose.onNodeWithContentDescription("Edit event 1").performClick()
        compose.runOnIdle { assertEquals(1L, selected); status = "SYNCED" }
        compose.onAllNodesWithContentDescription("Synced to cloud").assertCountEquals(2)
        compose.onNodeWithContentDescription("Not synced to cloud").assertDoesNotExist()
    }

    @Test fun compactCardsShowPlayersOpponentsAndPeriodsNewestFirst() {
        val player = PlayerEntity(id = 7, name = "Ada Guard", number = 12)
        fun event(id: Long, type: EventType, playerId: Long? = null) = LiveEvent(
            id, 1, playerId, type = type, period = 2, clockSecRemaining = 245,
            createdAt = id, teamScoreAtEvent = null, opponentScoreAtEvent = null,
            syncStatus = "SYNCED")
        compose.setContent { BasketballTrackerTheme {
            Box(Modifier.width(280.dp)) {
            PlayByPlayPanel("Visitors", listOf(event(1, EventType.TWO_MADE, 7),
                event(2, EventType.OPP_REB_O), event(3, EventType.PF_DRAWN, 7),
                event(4, EventType.PERIOD_END)), mapOf(7L to player), false, {}, Modifier.fillMaxSize())
            }
        } }
        compose.onNodeWithText("All").assertDoesNotExist()
        compose.onNodeWithText("Score").assertDoesNotExist()
        compose.onNodeWithText("Play By Play").assertDoesNotExist()
        compose.onAllNodesWithText("0 - 2").assertCountEquals(4)
        compose.onNodeWithText("Visitors").assertExists()
        compose.onAllNodesWithText("12. A. Guard").assertCountEquals(2)
        compose.onNodeWithText("FOUL DRAWN").assertExists()
        compose.onNodeWithText("PERIOD ENDED").assertExists()
        compose.onAllNodesWithText("Q2  \u00b7  4:05").assertCountEquals(4)
        assertTrue(compose.onNodeWithTag("game-event-4").fetchSemanticsNode().boundsInRoot.top <
            compose.onNodeWithTag("game-event-1").fetchSemanticsNode().boundsInRoot.top)
        for (id in 1..4) {
            val insideRow = hasAnyAncestor(hasTestTag("game-event-$id"))
            compose.onNode(hasContentDescription("Synced to cloud") and insideRow,
                useUnmergedTree = true).assertExists()
            compose.onNode(hasContentDescription("Edit event $id") and insideRow,
                useUnmergedTree = true).assertExists()
        }
    }

    @Test fun linkedActionHasOneHeaderAndUpdatesCloudStatusForAllMembers() {
        var reboundStatus by mutableStateOf("PENDING")
        var selected: Long? = null
        val player = PlayerEntity(id = 7, name = "Ada Guard", number = 12)
        fun event(id: Long, type: EventType, status: String) = LiveEvent(
            id, 1, if (type.isOpponentEvent()) null else 7, type = type,
            period = 1, clockSecRemaining = 300, createdAt = id,
            teamScoreAtEvent = null, opponentScoreAtEvent = null,
            actionGroupId = "miss", syncStatus = status)
        compose.setContent { BasketballTrackerTheme {
            Box(Modifier.width(280.dp)) {
                PlayByPlayPanel("Visitors", listOf(event(1, EventType.THREE_MISS, "SYNCED"),
                    event(2, EventType.OPP_REB_D, reboundStatus)), mapOf(7L to player), true,
                    { selected = it }, Modifier.fillMaxSize())
            }
        } }
        compose.onAllNodesWithText("SHOT MISSED").assertCountEquals(1)
        compose.onNodeWithText("3PA").assertIsDisplayed()
        compose.onNodeWithText("DREB").assertIsDisplayed()
        compose.onNodeWithText("12. A. Guard").assertIsDisplayed()
        compose.onNodeWithText("Visitors").assertIsDisplayed()
        compose.onNodeWithContentDescription("Not synced to cloud").assertExists()
        compose.onNodeWithContentDescription("Edit event 2").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit event 1").performClick()
        compose.runOnIdle { assertEquals(1L, selected); reboundStatus = "SYNCED" }
        compose.onAllNodesWithContentDescription("Synced to cloud").assertCountEquals(1)
        compose.onNodeWithContentDescription("Not synced to cloud").assertDoesNotExist()
    }

}
