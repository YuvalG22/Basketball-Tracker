package com.example.basketballtracker

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.SyncManager
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.LiveGameViewModel
import com.example.basketballtracker.features.livegame.ui.LiveRecordingContent
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy

class ReboundWorkflowTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: AppDatabase
    private val store = ViewModelStore()
    private var activeVm by mutableStateOf<LiveGameViewModel?>(null)
    private val vm get() = checkNotNull(activeVm)
    private var gameId = 0L
    private val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }
    private val misses = listOf(EventType.TWO_MISS, EventType.THREE_MISS, EventType.OPP_TWO_MISS, EventType.OPP_THREE_MISS)

    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader,
        arrayOf(T::class.java)) { _, _, _ -> throw java.io.IOException("Offline test") } as T

    private fun newViewModel() = LiveGameViewModel(
        LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline()),
        GamesRepository(db.gameDao(), offline()),
        SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(), db.playerSeasonStatsDao(),
            offline(), offline(), offline(), offline(), offline()), gameId, players)

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        gameId = runBlocking {
            db.playerDao().insertAll(players)
            GamesRepository(db.gameDao(), offline(), database = db).createGame(
                "Falcons", true, 1, 0, 600, false, null, null,
                players.map { it.id }, players.take(5).map { it.id })
        }
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
    }

    @After fun tearDown() {
        compose.runOnUiThread { store.clear() }
        db.close()
    }

    private fun show(width: Int = 390) {
        compose.setContent { BasketballTrackerTheme {
            Box(Modifier.width(width.dp)) { LiveRecordingContent(vm, {}) }
        } }
        compose.waitUntil(5000) { vm.ui.value.events.size == 5 }
        compose.runOnIdle { vm.selectPlayer(1) }
    }

    private fun miss(type: EventType) {
        val before = vm.ui.value.events.size
        compose.runOnIdle { vm.addEvent(type, shotMeta = ShotMeta(7f, 3f, 3f)) }
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingRebound.value != null }
        assertEquals(before + 1, vm.ui.value.events.size)
        assertEquals(type, vm.ui.value.events.last().type)
        compose.onNodeWithText("Rebound?").assertIsDisplayed()
        compose.onNodeWithText(if (type.isOpponentEvent()) "Defensive rebound" else "Offensive rebound").assertExists()
        (1..5).forEach { compose.onNodeWithText("#$it Player $it").assertExists() }
        compose.onNodeWithText("#6 Player 6").assertDoesNotExist()
    }

    private fun resolved() = compose.waitUntil(5000) { !vm.saving.value && vm.pendingRebound.value == null }

    @Test fun phoneRecordsBothTeamsReboundsAndKeepsMissesWhenSkipped() = exercise(390)
    @Test fun tabletRecordsBothTeamsReboundsAndKeepsMissesWhenSkipped() = exercise(1100)

    private fun exercise(width: Int) {
        show(width)
        compose.runOnIdle { vm.toggleClock() }
        compose.waitUntil(5000) { vm.ui.value.clock.isRunning }
        misses.forEach { type ->
            miss(type)
            // A bench player cannot receive a rebound from the pending shot.
            compose.runOnIdle { vm.confirmRebound(6) }
            assertNotNull(vm.pendingRebound.value)
            compose.onNodeWithText("#2 Player 2").performScrollTo().performClick()
            resolved()
            assertEquals(if (type.isOpponentEvent()) EventType.REB_DEF else EventType.REB_OFF, vm.ui.value.events.last().type)
            assertEquals(2L, vm.ui.value.events.last().playerId)
            assertTrue(vm.ui.value.clock.isRunning)
        }
        val box = computeBoxByPlayer(vm.ui.value.events, 600, 1, vm.ui.value.clock.secRemaining)
        assertEquals(2, box[2L]?.rebOff)
        assertEquals(2, box[2L]?.rebDef)
        misses.forEach { type ->
            miss(type)
            compose.onNodeWithText(if (type.isOpponentEvent()) "Opponent offensive rebound" else "Opponent defensive rebound")
                .performScrollTo().performClick()
            resolved()
            val rebound = vm.ui.value.events.last()
            assertEquals(if (type.isOpponentEvent()) EventType.OPP_REB_O else EventType.OPP_REB_D, rebound.type)
            assertNull(rebound.playerId)
            assertTrue(vm.ui.value.clock.isRunning)
        }
        listOf(EventType.THREE_MISS, EventType.OPP_TWO_MISS).forEach { type ->
            miss(type)
            val count = vm.ui.value.events.size
            compose.onNodeWithText("Close without rebound").performClick()
            resolved()
            assertEquals(count, vm.ui.value.events.size)
            assertTrue(vm.ui.value.clock.isRunning)
            assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        }
        listOf(EventType.TWO_MISS, EventType.OPP_THREE_MISS).forEach { type ->
            if (!vm.ui.value.clock.isRunning) compose.runOnIdle { vm.toggleClock() }
            miss(type)
            val count = vm.ui.value.events.size
            compose.onNodeWithText("Out of bounds").performScrollTo().performClick()
            resolved()
            assertEquals(count, vm.ui.value.events.size)
            assertFalse(vm.ui.value.clock.isRunning)
            val saved = runBlocking { db.gameDao().getById(gameId) }!!
            assertFalse(saved.isClockRunning)
            assertEquals(vm.ui.value.clock.secRemaining, saved.clockSecRemaining)
        }
        listOf(EventType.FT_MISS, EventType.OPP_FT_MISS).forEach { type ->
            val count = vm.ui.value.events.size
            compose.runOnIdle { vm.addEvent(type) }
            compose.waitUntil(5000) { !vm.saving.value && vm.ui.value.events.size == count + 1 }
            assertNull(vm.pendingRebound.value)
            compose.onNodeWithText("Rebound?").assertDoesNotExist()
        }
        assertEquals(0, computeTeamScore(vm.ui.value.events))
        assertEquals(0, computeOppScore(vm.ui.value.events))
    }

    @Test fun pendingReboundSurvivesRecreationAndClosingDoesNotDeleteTheMiss() {
        show()
        miss(EventType.THREE_MISS)
        val pending = vm.pendingRebound.value!!
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { vm.pendingRebound.value != null && vm.ui.value.events.size == 6 }
        assertEquals(pending, vm.pendingRebound.value)
        compose.onNodeWithText("Rebound?").assertIsDisplayed()
        compose.onNodeWithText("Close without rebound").performClick()
        resolved()
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { vm.ui.value.events.size == 6 }
        assertNull(vm.pendingRebound.value)
        assertEquals(EventType.THREE_MISS, vm.ui.value.events.last().type)
    }

    @Test fun foulDrawnSurvivesRecreationAndFailedSaveCanBeRetried() {
        show()
        compose.runOnIdle { vm.toggleClock() }
        compose.waitUntil(5000) { vm.ui.value.clock.isRunning }
        compose.onNodeWithText("OPP PF").performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingFoulDrawn.value != null }
        val pending = vm.pendingFoulDrawn.value!!
        assertFalse(vm.ui.value.clock.isRunning)
        (1..5).forEach { compose.onNodeWithText("#$it Player $it").assertExists() }
        compose.onNodeWithText("#6 Player 6").assertDoesNotExist()
        compose.runOnIdle { vm.confirmFoulDrawn(6) }
        assertEquals(6, vm.ui.value.events.size)
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { vm.pendingFoulDrawn.value != null && vm.ui.value.events.size == 6 }
        assertEquals(pending, vm.pendingFoulDrawn.value)
        assertFalse(vm.ui.value.clock.isRunning)
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_drawn BEFORE INSERT ON events
            WHEN NEW.type = 'PF_DRAWN' BEGIN SELECT RAISE(ABORT, 'Injected foul drawn failure'); END""") }
        compose.onNodeWithText("#2 Player 2").performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.error.value != null }
        assertEquals(6, vm.ui.value.events.size)
        assertNotNull(vm.pendingFoulDrawn.value)
        assertNotNull(runBlocking { db.eventDao().getDraft(gameId) })
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_drawn") }
        compose.onNodeWithText("#2 Player 2").performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingFoulDrawn.value == null && vm.ui.value.events.size == 7 }
        val drawn = vm.ui.value.events.last()
        assertEquals(EventType.PF_DRAWN, drawn.type)
        assertEquals(pending.period, drawn.period)
        assertEquals(pending.clockSecRemaining, drawn.clockSecRemaining)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        compose.runOnIdle { vm.deleteAction(drawn.id) }
        compose.waitUntil(5000) { !vm.saving.value && vm.ui.value.events.size == 5 }
        assertFalse(vm.ui.value.clock.isRunning)
    }

    @Test fun skippedFoulDrawnKeepsOpponentFoulEvenWithAnEmptyCourt() {
        show()
        players.take(5).forEach { player ->
            compose.runOnIdle { vm.subOut(player.id) }
            compose.waitUntil(5000) { !vm.saving.value && player.id !in computeOnCourtIds(vm.ui.value.events) }
        }
        assertTrue(computeOnCourtIds(vm.ui.value.events).isEmpty())
        val count = vm.ui.value.events.size
        compose.runOnIdle { vm.addEvent(EventType.OPP_PF) }
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingFoulDrawn.value != null }
        compose.onNodeWithText("No players on court").assertExists()
        compose.onNodeWithText("Skip player").performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingFoulDrawn.value == null }
        assertEquals(count + 1, vm.ui.value.events.size)
        assertEquals(EventType.OPP_PF, vm.ui.value.events.last().type)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
    }

    @Test fun failedWritesDoNotLoseOrDuplicateTheMissOrRebound() {
        show()
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_draft BEFORE INSERT ON pending_actions
            BEGIN SELECT RAISE(ABORT, 'Injected draft failure'); END""") }
        compose.runOnIdle { vm.addEvent(EventType.TWO_MISS) }
        compose.waitUntil(5000) { !vm.saving.value && vm.error.value != null }
        assertEquals(5, vm.ui.value.events.size)
        assertNull(vm.pendingRebound.value)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_draft") }
        miss(EventType.TWO_MISS)
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_rebound BEFORE INSERT ON events
            WHEN NEW.type = 'REB_OFF' BEGIN SELECT RAISE(ABORT, 'Injected rebound failure'); END""") }
        compose.onNodeWithText("#2 Player 2").performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.error.value != null }
        assertEquals(6, vm.ui.value.events.size)
        assertNotNull(vm.pendingRebound.value)
        assertNotNull(runBlocking { db.eventDao().getDraft(gameId) })
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_rebound") }
        compose.onNodeWithText("#2 Player 2").performClick()
        resolved()
        assertEquals(7, vm.ui.value.events.size)
        assertEquals(1, vm.ui.value.events.count { it.type == EventType.TWO_MISS })
        assertEquals(1, vm.ui.value.events.count { it.type == EventType.REB_OFF })
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
    }
}
