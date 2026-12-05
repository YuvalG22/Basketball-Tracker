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

class OpponentAssistWorkflowTest {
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
        !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingMadeShot.value == null && vm.ui.value.events.size == count
    }

    private fun made(type: EventType) {
        compose.runOnIdle { vm.addEvent(type, shotMeta = ShotMeta(7.5f, 3f, 1.425f)) }
        compose.waitUntil(5000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.pendingMadeShot.value != null }
        compose.onNodeWithText("Assisted?").assertIsDisplayed()
        assertEquals(5, vm.ui.value.events.size)
    }

    @Test fun yesRecordsLinkedOpponentAssistWithShotLocationAndUndoRemovesBoth() {
        show()
        made(EventType.OPP_TWO_MADE)
        compose.onNodeWithText("Yes", substring = false).performClick()
        settled(7)
        val events = vm.ui.value.events.takeLast(2)
        assertEquals(listOf(EventType.OPP_TWO_MADE, EventType.OPP_AST), events.map { it.type })
        assertTrue(events.all { it.playerId == null && it.assistedByPlayerId == null })
        assertNotNull(events.first().actionGroupId)
        assertEquals(events.first().actionGroupId, events.last().actionGroupId)
        assertEquals(events.first().clockSecRemaining, events.last().clockSecRemaining)
        assertEquals(7.5f, events.first().shotX!!, 0f)
        assertEquals(0, events.first().teamScoreAtEvent)
        assertEquals(2, events.first().opponentScoreAtEvent)
        assertEquals(2, computeOppScore(vm.ui.value.events))
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        compose.runOnIdle { vm.undoLast() }
        settled(5)
        assertEquals(0, computeOppScore(vm.ui.value.events))
    }

    @Test fun noRecordsOnlyThreePointsAndFreeThrowsDoNotPrompt() {
        show(900)
        made(EventType.OPP_THREE_MADE)
        compose.onNodeWithText("No", substring = false).performClick()
        settled(6)
        assertEquals(EventType.OPP_THREE_MADE, vm.ui.value.events.last().type)
        assertEquals(3, computeOppScore(vm.ui.value.events))
        assertEquals(0, computeTeamScore(vm.ui.value.events))
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        compose.runOnIdle { vm.addEvent(EventType.OPP_FT_MADE) }
        settled(7)
        assertEquals(4, computeOppScore(vm.ui.value.events))
        compose.onNodeWithText("Assisted?").assertDoesNotExist()
    }

    @Test fun pendingChoiceSurvivesRecreationAndCancelSavesNothing() {
        show()
        made(EventType.OPP_THREE_MADE)
        val pending = vm.pendingMadeShot.value
        compose.runOnUiThread { activeVm = newViewModel(); store.put("live", vm) }
        compose.waitUntil(5000) { vm.pendingMadeShot.value != null }
        assertEquals(pending, vm.pendingMadeShot.value)
        compose.onNodeWithText("Cancel basket").performClick()
        settled(5)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
    }

    @Test fun failedAssistSaveKeepsPreviewAndRetriesOnce() {
        show()
        made(EventType.OPP_TWO_MADE)
        runBlocking { db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_opponent_assist BEFORE INSERT ON events
            WHEN NEW.type = 'OPP_AST' BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""") }
        compose.onNodeWithText("Yes", substring = false).performClick()
        compose.waitUntil(5000) { vm.saveFailed.value }
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        assertNull(vm.pendingMadeShot.value)
        assertEquals(7, vm.ui.value.events.size)
        assertNotNull(runBlocking { db.eventDao().getDraft(gameId) })
        runBlocking { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_opponent_assist") }
        compose.onNodeWithText("Retry saving").performClick()
        settled(7)
        assertEquals(1, vm.ui.value.events.count { it.type == EventType.OPP_AST })
        compose.runOnIdle { vm.deleteAction(vm.ui.value.events.last().id) }
        settled(5)
    }
}
