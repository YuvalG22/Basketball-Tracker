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
import com.example.basketballtracker.features.livegame.ui.LiveRecordingContent
import com.example.basketballtracker.features.livegame.ui.FoulStage
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy

class FoulFlowWorkflowTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var db: AppDatabase
    private val store = ViewModelStore()
    private val viewModelJobs = mutableListOf<Job>()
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

    private fun step(action: () -> Unit) {
        compose.runOnIdle(action)
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } }
    }
    private fun restart() {
        val flow = vm.pendingFoulFlow.value
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingFoulFlow.value == flow && vm.ui.value.events.isNotEmpty() }
    }

    @Test fun bothTeamsCountsAndFinalMissRebounds() {
        show(1100)
        compose.onNodeWithText("Opponent Turnover").assertIsEnabled()
        compose.onNodeWithText("FT MADE").assertDoesNotExist()
        compose.onNodeWithText("STL").assertDoesNotExist()
        for (opponentFoul in listOf(true, false)) for (count in 1..3) {
            val before = vm.ui.value.events.size
            step { vm.addEvent(if (opponentFoul) EventType.OPP_PF else EventType.PF) }
            compose.onNodeWithText("Foul type").assertIsDisplayed()
            step { vm.chooseFoulKind(count != 2) }
            if (opponentFoul) step { vm.chooseFoulDrawn(2) }
            step { vm.chooseFreeThrowCount(count) }
            if (opponentFoul) {
                compose.onNodeWithText("Who is shooting?").assertDoesNotExist()
                compose.onNodeWithText("Change shooter").performClick()
                compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingFoulFlow.value?.stage == FoulStage.SHOOTER }
                step { vm.chooseFreeThrowShooter(3) }
            }
            val finalMiss = count != 1
            repeat(count) { index ->
                compose.onNodeWithText("Attempt ${index + 1} of $count").assertIsDisplayed()
                step { vm.recordFreeThrow(index == count - 1 && !finalMiss, index) }
                if (index < count - 1) assertNull(vm.pendingRebound.value)
            }
            assertNull(vm.pendingFoulFlow.value)
            if (finalMiss) {
                assertEquals(!opponentFoul, vm.pendingRebound.value!!.opponentMiss)
                compose.onNodeWithText(if (opponentFoul) "Offensive rebound" else "Defensive rebound").assertExists()
                step { vm.confirmRebound(2) }
            } else assertNull(vm.pendingRebound.value)
            compose.waitUntil(5000) { vm.ui.value.events.size == before + 1 + (if (opponentFoul) 1 else 0) + count + (if (finalMiss) 1 else 0) }
            val attempts = vm.ui.value.events.drop(before).filter { it.type in listOf(EventType.FT_MADE, EventType.FT_MISS, EventType.OPP_FT_MADE, EventType.OPP_FT_MISS) }
            assertEquals(count, attempts.size)
            assertTrue(attempts.all { it.playerId == if (opponentFoul) 3L else null })
            assertEquals(count, attempts.map { it.actionGroupId }.distinct().size)
        }
        assertEquals(1, computeTeamScore(vm.ui.value.events))
        assertEquals(1, computeOppScore(vm.ui.value.events))
        assertFalse(vm.ui.value.clock.isRunning)
    }

    @Test fun restartFailuresAndCancellationKeepExactlyTheSavedSteps() {
        show()
        step { vm.toggleClock() }
        step { vm.addEvent(EventType.OPP_PF) }
        restart()
        step { vm.chooseFoulKind(false) }
        restart()
        step { vm.chooseFoulDrawn(2) }
        restart()
        step { vm.chooseFreeThrowCount(3) }
        restart()
        step { vm.changeFreeThrowShooter() }
        step { vm.chooseFreeThrowShooter(3) }
        restart()
        val initial = vm.pendingFoulFlow.value!!
        step { vm.toggleClock(); vm.adjustPeriod(1); vm.subOut(1); vm.addEvent(EventType.TOV) }
        assertEquals(initial, vm.pendingFoulFlow.value)
        assertFalse(vm.ui.value.clock.isRunning)
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_ft BEFORE INSERT ON events
            WHEN NEW.type = 'FT_MADE' BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""") }
        compose.runOnIdle { vm.recordFreeThrow(true, 0) }
        compose.waitUntil(5000) { vm.saveFailed.value }
        assertNotNull(vm.error.value)
        assertEquals(initial.copy(completed = 1), vm.pendingFoulFlow.value)
        assertEquals(7, runBlocking { db.eventDao().getEvents(gameId).size })
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_ft") }
        step { vm.retrySaving() }
        restart()
        assertEquals(1, vm.pendingFoulFlow.value!!.completed)
        step { vm.recordFreeThrow(true, 0) } // stale attempt cannot be submitted again
        step { vm.cancelFoulFlow() }
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        compose.waitUntil(5000) { vm.ui.value.events.size == 8 }
        assertEquals(1, computeTeamScore(vm.ui.value.events))
        step { vm.undoLast() }
        compose.waitUntil(5000) { vm.ui.value.events.size == 7 }
        assertEquals(0, computeTeamScore(vm.ui.value.events))
        step { vm.undoLast() }
        compose.waitUntil(5000) { !vm.saving.value && vm.ui.value.events.size == 5 }
        step { vm.selectPlayer(1); vm.addEvent(EventType.PF) }
        step { vm.chooseFoulKind(false) }
        step { vm.chooseFreeThrowCount(0) }
        assertNull(vm.pendingFoulFlow.value)
        assertNull(vm.pendingRebound.value)
    }

    @Test fun technicalRecipientsCountCorrectlyAndMissesEndWithoutRebounds() {
        show(1100)
        for (opponentFoul in listOf(false, true)) {
            for (recipient in listOf("BENCH", "COACH", "PLAYER")) {
                step { vm.startTechnicalFoul(opponentFoul) }
                compose.onNodeWithText("Who received the technical foul?").assertIsDisplayed()
                restart()
                step { vm.chooseTechnicalRecipient(recipient, if (opponentFoul || recipient != "PLAYER") null else 2) }
                compose.onNodeWithText("Who drew the foul?").assertDoesNotExist()
                compose.onNodeWithText("2 free throws").assertDoesNotExist()
                val throws = if (recipient == "COACH") 0 else 1
                step { vm.chooseFreeThrowCount(throws) }
                if (throws == 1) {
                    if (opponentFoul) step { vm.chooseFreeThrowShooter(3) }
                    step { vm.recordFreeThrow(false, 0) }
                }
                assertNull(vm.pendingFoulFlow.value)
                assertNull(vm.pendingRebound.value)
            }
        }
        val events = vm.ui.value.events
        assertEquals(1, computeTeamFoulsThisPeriod(events, gameId, 1))
        assertEquals(1, computeOpponentFoulsThisPeriod(events, gameId, 1))
        assertEquals(1, computeBoxByPlayer(events, 600, 1, 600)[2L]?.pf)
        assertEquals(0, events.count { it.type == EventType.PF_DRAWN })
        assertEquals(0, computeTeamScore(events))
        assertEquals(0, computeOppScore(events))
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        // The normal drawn-player path now bypasses the shooter picker.
        step { vm.addEvent(EventType.OPP_PF) }
        step { vm.chooseFoulKind(true) }
        step { vm.chooseFoulDrawn(4) }
        step { vm.chooseFreeThrowCount(1) }
        assertEquals(FoulStage.ATTEMPT, vm.pendingFoulFlow.value!!.stage)
        assertEquals(4L, vm.pendingFoulFlow.value!!.shooterId)
        step { vm.recordFreeThrow(true, 0) }
        assertEquals(4L, vm.ui.value.events.last().playerId)
    }
}
