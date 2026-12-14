package com.example.basketballtracker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import java.io.File
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.*
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.*
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy

class LiveScreenWorkflowTest {
    @get:Rule val compose = createComposeRule()
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ ->
        throw java.io.IOException("Offline test")
    } as T

    @Test fun narrowScreenRecordsAssistedBasketAndUndoesItTogether() = exercise(390)
    @Test fun tabletRecordsAssistedBasketAndUndoesItTogether() = exercise(1200)
    @Test fun mediumScreenRecordsAssistedBasketAndUndoesItTogether() = exercise(1000)

    private fun exercise(width: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val store = ViewModelStore()
        val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }
        val gameId = runBlocking {
            db.playerDao().insertAll(players)
            GamesRepository(db.gameDao(), offline(), database = db).createGame(
                "Falcons", true, 1, 0, 600, false, null, null,
                players.map { it.id }, players.take(5).map { it.id })
        }
        lateinit var vm: LiveGameViewModel
        compose.runOnUiThread {
            vm = LiveGameViewModel(LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline()),
                GamesRepository(db.gameDao(), offline()),
                SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(), db.playerSeasonStatsDao(),
                    offline(), offline(), offline(), offline(), offline()), gameId, players)
            store.put("live", vm)
        }
        try {
            val restoration = StateRestorationTester(compose)
            restoration.setContent { BasketballTrackerTheme { Box(Modifier.width(width.dp)) { LiveRecordingContent(vm, {}) } } }
            compose.waitUntil(5000) { vm.ui.value.events.size == 5 }
            compose.onNodeWithContentDescription("Scoreboard menu").performClick()
            compose.onNodeWithText("Stats").performClick()
            compose.onNodeWithText("BOX SCORE").assertIsDisplayed()
            compose.onNodeWithText("PTS").assertIsDisplayed()
            compose.onNodeWithText("Player 1").assertIsDisplayed()
            assertEquals(5, vm.ui.value.events.size)
            assertFalse(vm.ui.value.clock.isRunning)
            assertEquals(600, vm.ui.value.clock.secRemaining)
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("BOX SCORE").assertDoesNotExist()
            compose.onNodeWithTag("live-full-court").assertIsDisplayed()
            if (width >= 1100) {
                val body = compose.onNodeWithTag("live-body").getUnclippedBoundsInRoot()
                val court = compose.onNodeWithTag("live-full-court").getUnclippedBoundsInRoot()
                val roster = compose.onNodeWithTag("live-roster").getUnclippedBoundsInRoot()
                val info = compose.onNodeWithTag("live-game-info").getUnclippedBoundsInRoot()
                assertEquals((body.left.value + body.right.value) / 2, (court.left.value + court.right.value) / 2, 1f)
                assertEquals((roster.right - roster.left).value, (info.right - info.left).value, 1f)
                assertEquals(28f / 15f, (court.right - court.left).value / (court.bottom - court.top).value, .01f)
                compose.onNodeWithText("Opponent shooting").assertDoesNotExist()
                compose.onNodeWithTag("live-roster-list").performScrollToNode(hasText("Bench"))
                compose.onNodeWithText("Bench").assertIsDisplayed()
                compose.onNodeWithTag("live-roster-list").performScrollToIndex(0)
            }
            compose.onNodeWithText("OPP 2PT MADE").assertDoesNotExist()
            compose.onNodeWithText("OPP 3PT MISS").assertDoesNotExist()
            val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
            File(context.getExternalFilesDir(null), "live-court-$width.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertEquals(players.take(5).map { it.id }.toSet(), computeOnCourtIds(vm.ui.value.events))
            assertFalse(vm.ui.value.clock.isRunning)
            assertEquals(600, vm.ui.value.clock.secRemaining)
            assertEquals(0, computeTeamScore(vm.ui.value.events))
            compose.onNodeWithText("Substitute", ignoreCase = false).assertDoesNotExist()
            compose.onNodeWithText("On Court").assertDoesNotExist()
            // Opponent fouls can be recorded without selecting one of our players.
            compose.runOnIdle { vm.toggleClock() }
            compose.waitUntil(5000) { vm.ui.value.clock.isRunning }
            compose.onNodeWithText("Opponent Foul").performScrollTo().performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 6 }
            val foul = vm.ui.value.events.last()
            assertEquals(EventType.OPP_PF, foul.type)
            assertNull(foul.playerId)
            assertFalse(vm.ui.value.clock.isRunning)
            assertEquals(foul.clockSecRemaining, vm.ui.value.clock.secRemaining)
            compose.waitUntil(5000) { runBlocking {
                db.gameDao().getById(gameId)?.let {
                    !it.isClockRunning && it.clockSecRemaining == foul.clockSecRemaining && it.lastClockStartedAt == null
                } == true
            } }
            assertEquals(1, computeOpponentFoulsThisPeriod(vm.ui.value.events, gameId, 1))
            assertEquals(0, computeOppScore(vm.ui.value.events))
            compose.onNodeWithText("Normal foul").performClick()
            compose.onNodeWithText("Who drew the foul?").assertIsDisplayed()
            compose.onNodeWithText("#2 Player 2").performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.pendingFoulDrawn.value == null && vm.ui.value.events.size == 7 }
            compose.onNodeWithText("No free throws").performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.pendingFoulFlow.value == null }
            val drawn = vm.ui.value.events.last()
            assertEquals(EventType.PF_DRAWN, drawn.type)
            assertEquals(2L, drawn.playerId)
            assertEquals(foul.actionGroupId, drawn.actionGroupId)
            assertEquals(foul.period, drawn.period)
            assertEquals(foul.clockSecRemaining, drawn.clockSecRemaining)
            assertEquals(1, computeBoxByPlayer(vm.ui.value.events, 600, 1, vm.ui.value.clock.secRemaining)[2L]?.foulsDrawn)
            assertEquals(0, computeBoxByPlayer(vm.ui.value.events, 600, 1, vm.ui.value.clock.secRemaining)[2L]?.pf)
            compose.runOnIdle { vm.undoLast() }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 5 }
            // Other actions leave the clock running; our fouls stop it too.
            compose.runOnIdle { vm.selectPlayer(1); vm.toggleClock() }
            compose.waitUntil(5000) { vm.ui.value.clock.isRunning }
            compose.onNodeWithText("Turnover").performScrollTo().performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
            compose.onNodeWithText("Other", substring = false).performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 6 }
            assertTrue(vm.ui.value.clock.isRunning)
            compose.runOnIdle { vm.undoLast() }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 5 }
            compose.onNodeWithText("Personal Foul", substring = false).performScrollTo().performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 6 }
            val teamFoul = vm.ui.value.events.last()
            assertEquals(EventType.PF, teamFoul.type)
            assertFalse(vm.ui.value.clock.isRunning)
            assertEquals(teamFoul.clockSecRemaining, vm.ui.value.clock.secRemaining)
            compose.waitUntil(5000) { runBlocking {
                db.gameDao().getById(gameId)?.let {
                    !it.isClockRunning && it.clockSecRemaining == teamFoul.clockSecRemaining && it.lastClockStartedAt == null
                } == true
            } }
            compose.onNodeWithText("Cancel remaining steps").performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.pendingFoulFlow.value == null }
            compose.runOnIdle { vm.undoLast() }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 5 }
            assertFalse(vm.ui.value.clock.isRunning)
            if (width < 1100) compose.onNodeWithText("Roster").assertExists()
            compose.runOnIdle { vm.selectPlayer(1); vm.addEvent(EventType.TWO_MADE, shotMeta = ShotMeta(7f, 3f, 3f)) }
            compose.waitUntil(5000) { vm.pendingMadeShot.value != null && !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } }
            compose.onNodeWithText("Assist?").assertIsDisplayed()
            val pending = vm.pendingMadeShot.value!!
            compose.onNodeWithText("#2  Player 2").performClick()
            compose.waitUntil(5000) { vm.pendingMadeShot.value == null && !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 7 }
            assertEquals(2, computeTeamScore(vm.ui.value.events))
            val recorded = vm.ui.value.events.filter { it.type == EventType.TWO_MADE || it.type == EventType.AST }
            assertEquals(2, recorded.size)
            assertTrue(recorded.all { it.period == pending.period && it.clockSecRemaining == pending.clockSecRemaining })
            assertEquals(1, recorded.map { it.actionGroupId }.distinct().size)
            if (width >= 1100) {
                // Tablet play by play is visible in the right panel.
                compose.onNodeWithText("Game Events").assertDoesNotExist()
                compose.runOnIdle { vm.undoLast() }
                compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 5 }
                assertEquals(0, computeTeamScore(vm.ui.value.events))
                return
            }
            compose.runOnIdle { vm.addEvent(EventType.OPP_PF) }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 8 }
            assertFalse(vm.ui.value.clock.isRunning)
            val laterFoul = vm.ui.value.events.last().id
            compose.onNodeWithText("Normal foul").performClick()
            compose.onNodeWithText("Skip player").performClick()
            compose.onNodeWithText("No free throws").performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.pendingFoulDrawn.value == null }
            compose.onNodeWithText("Game Events").performClick()
            compose.onNodeWithTag("action-feed").performScrollToNode(hasContentDescription("Edit event ${recorded.first().id}"))
            compose.onNodeWithContentDescription("Edit event ${recorded.first().id}").performClick()
            compose.onNodeWithText("Delete event", useUnmergedTree = true).performScrollTo().performClick()
            compose.onNodeWithText("These linked events will be deleted:").assertExists()
            compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
            assertEquals(8, vm.ui.value.events.size)
            compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("action-feed").performScrollToNode(hasContentDescription("Edit event ${recorded.first().id}"))
            compose.onNodeWithContentDescription("Edit event ${recorded.first().id}").performClick()
            compose.onNodeWithText("Delete event", useUnmergedTree = true).performScrollTo().performClick()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Delete event?").assertExists()
            runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_ui_delete BEFORE UPDATE ON events
                WHEN NEW.type = 'AST' AND NEW.syncStatus = 'PENDING_DELETE'
                BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""") }
            compose.onNodeWithText("Delete", useUnmergedTree = true).performClick()
            compose.waitUntil(5000) { vm.saveFailed.value }
            compose.onNodeWithText("Delete event?").assertExists()
            assertEquals(8, vm.ui.value.events.size)
            runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_ui_delete") }
            compose.onNodeWithText("Retry saving").performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 6 }
            assertTrue(vm.ui.value.events.any { it.id == laterFoul })
            assertEquals(0, computeTeamScore(vm.ui.value.events))
            compose.runOnIdle { vm.deleteAction(laterFoul) }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.events.size == 5 }
            compose.runOnIdle { vm.substitute(1, 6) }
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && 6L in computeOnCourtIds(vm.ui.value.events) }
            assertFalse(1L in computeOnCourtIds(vm.ui.value.events))
            val swap = vm.ui.value.events.last().let { last ->
                vm.ui.value.events.first { it.actionGroupId == last.actionGroupId && it.actionGroupId != null }
            }
            compose.onNodeWithContentDescription("Edit event ${swap.id}").performClick()
            compose.onNodeWithText("Delete event", useUnmergedTree = true).performScrollTo().performClick()
            compose.onNodeWithText("Delete", useUnmergedTree = true).performClick()
            compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && 1L in computeOnCourtIds(vm.ui.value.events) }
            assertFalse(6L in computeOnCourtIds(vm.ui.value.events))
        } finally { compose.runOnUiThread { store.clear() }; db.close() }
    }
}
