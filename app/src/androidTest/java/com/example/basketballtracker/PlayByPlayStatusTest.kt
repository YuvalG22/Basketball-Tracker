package com.example.basketballtracker

import androidx.compose.runtime.*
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

    @Test fun allRowsIncludingPeriodMarkersHaveDeleteAndLiveSyncStatus() {
        var status by mutableStateOf("PENDING")
        var enabled by mutableStateOf(false)
        var selected: Long? = null
        fun event(id: Long, type: EventType, sync: String) = LiveEvent(id, 1, null, type = type,
            period = 1, clockSecRemaining = 600, createdAt = id,
            teamScoreAtEvent = null, opponentScoreAtEvent = null, syncStatus = sync)
        compose.setContent { BasketballTrackerTheme {
            PlayByPlayPanel("Visitors", listOf(event(1, EventType.PERIOD_START, "SYNCED"),
                event(2, EventType.OPP_PF, status)), emptyMap(), true, { selected = it },
                Modifier.fillMaxSize(), deletionEnabled = enabled)
        } }
        compose.onNodeWithContentDescription("Delete event 1").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Delete event 2").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Not synced to cloud").assertExists()
        compose.onNodeWithContentDescription("Synced to cloud").assertExists()
        compose.runOnIdle { status = "UPLOADING"; enabled = true }
        compose.onNodeWithContentDescription("Not synced to cloud").assertExists()
        compose.onNodeWithContentDescription("Delete event 1").performClick()
        compose.runOnIdle { assertEquals(1L, selected); status = "SYNCED" }
        compose.onAllNodesWithContentDescription("Synced to cloud").assertCountEquals(2)
        compose.onNodeWithContentDescription("Not synced to cloud").assertDoesNotExist()
    }

    @Test fun gameEventsUseOneRowStructureForPlayersOpponentsAndPeriods() {
        val player = PlayerEntity(id = 7, name = "Ada Guard", number = 12)
        fun event(id: Long, type: EventType, playerId: Long? = null) = LiveEvent(
            id, 1, playerId, type = type, period = 2, clockSecRemaining = 245,
            createdAt = id, teamScoreAtEvent = null, opponentScoreAtEvent = null,
            syncStatus = "SYNCED")
        compose.setContent { BasketballTrackerTheme {
            PlayByPlayPanel("Visitors", listOf(event(1, EventType.TWO_MADE, 7),
                event(2, EventType.OPP_REB_O), event(3, EventType.PF_DRAWN, 7),
                event(4, EventType.PERIOD_END)), mapOf(7L to player), false, {}, Modifier.fillMaxSize())
        } }
        compose.onNodeWithText("All").assertDoesNotExist()
        compose.onNodeWithText("Score").assertDoesNotExist()
        compose.onNodeWithText("Play By Play").assertDoesNotExist()
        compose.onNodeWithText("0 - 2").assertExists()
        compose.onNodeWithText("Visitors").assertExists()
        compose.onAllNodesWithText("#12 Ada Guard").assertCountEquals(2)
        compose.onNodeWithText("Foul drawn").assertExists()
        compose.onNodeWithText("Period ended").assertExists()
        compose.onAllNodesWithText("4:05").assertCountEquals(4)
        compose.onAllNodesWithText("Q2").assertCountEquals(4)
        for (id in 1..4) {
            val insideRow = hasAnyAncestor(hasTestTag("game-event-$id"))
            compose.onNode(hasContentDescription("Synced to cloud") and insideRow,
                useUnmergedTree = true).assertExists()
            compose.onNode(hasContentDescription("Delete event $id") and insideRow,
                useUnmergedTree = true).assertExists()
        }
    }
}
