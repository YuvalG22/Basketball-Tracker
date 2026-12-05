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
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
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
import com.example.basketballtracker.features.livegame.ui.TurnoverCause
import com.example.basketballtracker.features.livegame.ui.LiveRecordingContent
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy

class TurnoverWorkflowTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: AppDatabase
    private val store = ViewModelStore()
    private val viewModelJobs = mutableListOf<Job>()
    private var activeVm by mutableStateOf<LiveGameViewModel?>(null)
    private val vm get() = checkNotNull(activeVm)
    private var gameId = 0L
    private val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }

    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader,
        arrayOf(T::class.java)) { _, _, _ -> throw java.io.IOException("Offline test") } as T

    private fun newViewModel() = LiveGameViewModel(
        LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline()),
        GamesRepository(db.gameDao(), offline()),
        SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(), db.playerSeasonStatsDao(),
            offline(), offline(), offline(), offline(), offline()), gameId, players).also { viewModelJobs += it.viewModelScope.coroutineContext[Job]!! }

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
        runBlocking { viewModelJobs.forEach { it.join() } }
        db.close()
    }

    private fun show(width: Int = 390) {
        compose.setContent { BasketballTrackerTheme {
            Box(Modifier.width(width.dp)) { LiveRecordingContent(vm, {}) }
        } }
        compose.waitUntil(5000) { !vm.saving.value && vm.ui.value.events.size == 5 }
        compose.runOnIdle { vm.selectPlayer(1) }
    }


    private fun settled(count: Int) = compose.waitUntil(5000) {
        !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value == null && vm.ui.value.events.size == count
    }

    @Test fun opponentTurnoverSelectsOnCourtStealerAndUndoRemovesBothEvents() {
        show()
        compose.onNodeWithText("Opponent Turnover").performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
        compose.onNodeWithText("Steal", substring = false).performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value?.choosingStealer == true }
        compose.onNodeWithText("Who stole the ball?").assertIsDisplayed()
        compose.onNodeWithText("#6 Player 6").assertDoesNotExist()
        compose.runOnIdle { vm.confirmSteal(6) }
        assertEquals(5, vm.ui.value.events.size)
        compose.onNodeWithText("#2 Player 2").performScrollTo().performClick()
        settled(7)
        val pair = vm.ui.value.events.takeLast(2)
        assertEquals(listOf(EventType.OPP_TOV, EventType.STL), pair.map { it.type })
        assertEquals(2L, pair.last().playerId)
        assertNotNull(pair.first().actionGroupId)
        assertEquals(pair.first().actionGroupId, pair.last().actionGroupId)
        compose.runOnIdle { vm.undoLast() }
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == 5 }
    }

    @Test fun ownTurnoverRecordsOpponentStealAndOutOfBoundsPausesClock() {
        show()
        compose.runOnIdle { vm.toggleClock() }
        compose.onNodeWithText("Turnover", substring = false).performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
        compose.onNodeWithText("Steal", substring = false).performClick()
        settled(7)
        assertEquals(EventType.OPP_STL, vm.ui.value.events.last().type)
        assertNull(vm.ui.value.events.last().playerId)
        assertTrue(vm.ui.value.clock.isRunning)
        compose.onNodeWithText("Turnover", substring = false).performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
        compose.onNodeWithText("Out of bounds", substring = false).performClick()
        settled(8)
        assertEquals("OUT_OF_BOUNDS", vm.ui.value.events.last().turnoverCause)
        assertFalse(vm.ui.value.clock.isRunning)
    }

    @Test fun pendingStealerSurvivesRecreationAndCancelSavesNothing() {
        show()
        compose.onNodeWithText("Opponent Turnover").performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
        compose.onNodeWithText("Steal", substring = false).performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value?.choosingStealer == true }
        val pending = vm.pendingTurnover.value
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { vm.pendingTurnover.value != null }
        assertEquals(pending, vm.pendingTurnover.value)
        compose.onNodeWithText("Back", substring = false).performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value?.choosingStealer == false }
        compose.onNodeWithText("Cancel turnover").performClick()
        settled(5)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
    }

    @Test fun failedStealSaveRollsBackBothEventsAndAllowsRetry() {
        show()
        compose.onNodeWithText("Opponent Turnover").performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value != null }
        compose.onNodeWithText("Steal", substring = false).performClick()
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingTurnover.value?.choosingStealer == true }
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_steal BEFORE INSERT ON events
            WHEN NEW.type = 'STL' BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""") }
        compose.onNodeWithText("#2 Player 2").performScrollTo().performClick()
        compose.waitUntil(5000) { vm.saveFailed.value }
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        assertEquals(7, vm.ui.value.events.size)
        assertNull(vm.pendingTurnover.value)
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_steal") }
        compose.onNodeWithText("Retry saving").performClick()
        settled(7)
    }
}
