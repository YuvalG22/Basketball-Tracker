package com.example.basketballtracker

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.SyncManager
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.*
import com.example.basketballtracker.features.livegame.ui.panels.actionFeedCards
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/** A compressed scrimmage through the real recording flows, isolated from user games. */
class QuickGameSimulationTest {
    @get:Rule val compose = createComposeRule()
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java)
    ) { _, _, _ -> throw java.io.IOException("Offline simulation") } as T

    @Test fun shortScrimmageCoversEveryEventAndReconcilesTheGame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val store = ViewModelStore()
        val players = listOf("Alex", "Ben", "Chris", "Dan", "Eli", "Finn")
            .mapIndexed { i, name -> PlayerEntity(id = i + 1L, name = name, number = i + 1) }
        val gameId = runBlocking {
            db.playerDao().insertAll(players)
            GamesRepository(db.gameDao(), offline(), database = db).createGame(
                "Falcons - quick simulation", true, 1, System.currentTimeMillis(), 600,
                false, null, null, players.map { it.id }, players.take(5).map { it.id })
        }
        lateinit var vm: LiveGameViewModel
        compose.runOnUiThread {
            vm = LiveGameViewModel(
                LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline()),
                GamesRepository(db.gameDao(), offline()),
                SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(),
                    db.playerSeasonStatsDao(), offline(), offline(), offline(), offline(), offline()),
                gameId, players)
            store.put("simulation", vm)
        }
        fun step(action: () -> Unit) {
            compose.runOnIdle(action)
            compose.waitUntil(5000) {
                !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size }
            }
            assertFalse("A recording action failed: ${vm.error.value}",
                vm.error.value?.startsWith("Could not") == true)
        }
        fun advance() = step { vm.adjustClock(-20) }
        fun shot(type: EventType, shooter: Long = 1, assist: Long? = null, opponentAssisted: Boolean = false) {
            advance()
            step { vm.selectPlayer(shooter); vm.addEvent(type, shotMeta =
                if (type in setOf(EventType.THREE_MADE, EventType.THREE_MISS,
                        EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS)) ShotMeta(7.5f, 9f, 7.425f)
                else ShotMeta(7.5f, 3f, 1.425f)) }
            if (type == EventType.TWO_MADE || type == EventType.THREE_MADE) {
                compose.onNodeWithText("Assist?").assertIsDisplayed()
                step { vm.confirmMadeShot(assist) }
            } else if (type == EventType.OPP_TWO_MADE || type == EventType.OPP_THREE_MADE) {
                compose.onNodeWithText("Assisted?").assertIsDisplayed()
                step { vm.confirmOpponentMadeShot(opponentAssisted) }
            }
        }
        fun foul(opponent: Boolean, shooter: Long, andOne: Boolean = false) {
            step { vm.selectPlayer(shooter); vm.addEvent(if (opponent) EventType.OPP_PF else EventType.PF) }
            assertFalse(vm.ui.value.clock.isRunning)
            step { vm.chooseFoulKind(true) }
            if (opponent) step { vm.chooseFoulDrawn(shooter) }
            step { vm.chooseFreeThrowCount(if (andOne) 1 else 2) }
            step { vm.recordFreeThrow(true, 0) }
            if (!andOne) {
                step { vm.recordFreeThrow(false, 1) }
                assertNotNull(vm.pendingRebound.value)
                step { vm.confirmRebound(if (opponent) null else 4) }
            }
        }
        try {
            compose.setContent { BasketballTrackerTheme { LiveRecordingContent(vm, {}) } }
            compose.waitUntil(5000) { vm.ui.value.events.size == 5 }
            compose.onNodeWithTag("live-full-court").assertIsDisplayed()
            step { vm.addEvent(EventType.PERIOD_START, noPlayer = true) }
            step { vm.toggleClock() }
            compose.waitUntil(5000) { vm.ui.value.clock.isRunning }
            step { vm.toggleClock() }
            assertFalse(vm.ui.value.clock.isRunning)

            shot(EventType.TWO_MADE, 1, 2)
            shot(EventType.OPP_THREE_MADE, opponentAssisted = true)
            shot(EventType.TWO_MISS, 3)
            compose.onNodeWithText("Rebound?").assertIsDisplayed()
            step { vm.confirmRebound(4) }
            shot(EventType.THREE_MADE, 2, 1)
            shot(EventType.OPP_TWO_MISS)
            step { vm.confirmRebound(null) }
            shot(EventType.OPP_TWO_MADE)
            shot(EventType.THREE_MISS, 5)
            step { vm.startBlockChoice() }
            assertEquals(EventType.OPP_BLK, vm.ui.value.events.last().type)
            step { vm.confirmRebound(null) }
            shot(EventType.OPP_THREE_MISS)
            step { vm.startBlockChoice() }
            step { vm.confirmBlock(5) }
            step { vm.confirmRebound(4) }

            advance()
            step { vm.selectPlayer(1); vm.addEvent(EventType.TOV) }
            step { vm.chooseTurnoverCause(TurnoverCause.STEAL) }
            assertEquals(EventType.OPP_STL, vm.ui.value.events.last().type)
            advance()
            step { vm.addEvent(EventType.OPP_TOV) }
            step { vm.chooseTurnoverCause(TurnoverCause.STEAL) }
            step { vm.confirmSteal(2) }
            step { vm.substitute(1, 6) }
            assertEquals(setOf(2L, 3L, 4L, 5L, 6L), computeOnCourtIds(vm.ui.value.events))

            advance(); foul(true, 2)
            advance(); foul(false, 3)
            shot(EventType.TWO_MADE, 6)
            foul(true, 6, andOne = true)
            // Rare events are deliberate coverage cases in this compressed scrimmage.
            for (opponent in listOf(false, true)) for (recipient in listOf("PLAYER", "BENCH", "COACH")) {
                advance()
                step { vm.startTechnicalFoul(opponent) }
                step { vm.chooseTechnicalRecipient(recipient, if (!opponent && recipient == "PLAYER") 3 else null) }
                step { vm.chooseFreeThrowCount(1) }
                if (opponent) step { vm.chooseFreeThrowShooter(2) }
                step { vm.recordFreeThrow(true, 0) }
                assertNull("Technical free throws must not prompt rebounds", vm.pendingRebound.value)
            }

            val baseline = vm.ui.value.events.size
            shot(EventType.THREE_MADE, 6, 2)
            step { vm.undoLast() }
            assertEquals(baseline, vm.ui.value.events.size)
            assertEquals(12, computeTeamScore(vm.ui.value.events))
            shot(EventType.TWO_MADE, 6, 2)
            val removable = vm.ui.value.events.last().id
            step { vm.deleteAction(removable) }
            assertEquals(baseline, vm.ui.value.events.size)
            assertEquals(12, computeTeamScore(vm.ui.value.events))

            step { vm.adjustClock(-vm.ui.value.clock.secRemaining) }
            step { vm.nextQuarter() }
            compose.waitUntil(5000) { vm.ui.value.clock.period == 2 }
            val events = runBlocking { db.eventDao().getEvents(gameId) }.map { it.toDomain() }
            assertEquals("Missing event types", EventType.entries.toSet(), events.map { it.type }.toSet())
            val boxes = computeBoxByPlayer(events, 600, 2, 600)
            assertEquals(12, computeTeamScore(events))
            assertEquals(9, computeOppScore(events))
            assertEquals(12, boxes.values.sumOf { it.pts })
            assertEquals(3000, boxes.values.sumOf { it.secondsPlayed })
            assertEquals(15, boxes.values.sumOf { it.plusMinus })
            assertEquals(2, boxes.values.sumOf { it.ast })
            assertEquals(3, boxes.values.sumOf { it.rebTotal })
            assertEquals(1, boxes.values.sumOf { it.tov })
            assertEquals(1, boxes.values.sumOf { it.stl })
            assertEquals(1, boxes.values.sumOf { it.blk })
            assertEquals(2, boxes.values.sumOf { it.pf })
            assertEquals(2, boxes.values.sumOf { it.foulsDrawn })
            assertEquals(5, boxes.values.sumOf { it.ftm })
            assertEquals(6, boxes.values.sumOf { it.fta })
            assertEquals(5, boxes.values.sumOf { it.fga })
            assertEquals(5, computeOnCourtIds(events).size)
            assertNull(runBlocking { db.eventDao().getDraft(gameId) })
            val feed = actionFeedCards(events)
            assertEquals(events.size, feed.sumOf { it.events.size })
            assertEquals(EventType.PERIOD_START, feed.first().first.type)
            assertEquals(2, feed.first().first.period)
            assertEquals(600, feed.first().first.clockSecRemaining)
            assertEquals(12, feed.first().last.teamScoreAtEvent)
            assertEquals(9, feed.first().last.opponentScoreAtEvent)
            var team = 0
            var opponent = 0
            events.forEach { e ->
                team += when (e.type) { EventType.FT_MADE -> 1; EventType.TWO_MADE -> 2; EventType.THREE_MADE -> 3; else -> 0 }
                opponent += when (e.type) { EventType.OPP_FT_MADE -> 1; EventType.OPP_TWO_MADE -> 2; EventType.OPP_THREE_MADE -> 3; else -> 0 }
                e.teamScoreAtEvent?.let { assertEquals("Team snapshot at ${e.id}", team, it) }
                e.opponentScoreAtEvent?.let { assertEquals("Opponent snapshot at ${e.id}", opponent, it) }
                if (e.type.requiresPlayer()) assertTrue(e.playerId in players.map { it.id })
                assertTrue(e.clockSecRemaining in 0..600)
            }
            val artifacts = File(context.getExternalFilesDir(null), "quick-simulation").apply { mkdirs() }
            compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
                File(artifacts, "live.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            step { vm.endGame() }
            val saved = runBlocking { db.gameDao().getById(gameId) }!!
            assertEquals(GameStatus.FINISHED, saved.status)
            assertEquals(12, saved.teamScore)
            assertEquals(9, saved.opponentScore)
            assertFalse(saved.isClockRunning)
            val report = JSONObject().put("score", "12-9").put("eventTypesCovered", EventType.entries.size)
                .put("eventCount", events.size).put("playerSeconds", 3000).put("sumPlusMinus", 15)
                .put("eventCounts", JSONObject(events.groupingBy { it.type.name }.eachCount()))
                .put("events", JSONArray(events.map { e -> JSONObject().put("type", e.type.name)
                    .put("playerId", e.playerId).put("period", e.period).put("clock", e.clockSecRemaining)
                    .put("group", e.actionGroupId).put("team", e.teamScoreAtEvent).put("opponent", e.opponentScoreAtEvent) }))
            File(artifacts, "report.json").writeText(report.toString(2))
            println("QUICK_SIMULATION_OK types=${EventType.entries.size} events=${events.size} score=12-9 playerSeconds=3000 plusMinus=15")
        } finally {
            compose.runOnUiThread { store.clear() }
            db.close()
        }
    }
}
