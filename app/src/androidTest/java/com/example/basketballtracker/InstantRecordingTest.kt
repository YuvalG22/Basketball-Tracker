package com.example.basketballtracker

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import org.junit.Rule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.SyncManager
import com.example.basketballtracker.core.data.db.MIGRATION_25_26
import com.example.basketballtracker.core.data.db.dao.EventDao
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.lang.reflect.Proxy

class InstantRecordingTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var db: AppDatabase
    private lateinit var vm: LiveGameViewModel
    private val store = ViewModelStore()
    private var gameId = 0L
    private var gate: CompletableDeferred<Unit>? = null
    private var failWrites = false
    private var historyReads = 0
    private val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader,
        arrayOf(T::class.java)) { _, _, _ -> throw java.io.IOException("Offline") } as T
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(10000) { while (!condition()) delay(10) }
    }

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, AppDatabase::class.java).build()
        gameId = runBlocking {
            db.playerDao().insertAll(players)
            val id = db.gameDao().insert(GameEntity(opponentName = "Visitors", isHomeGame = true,
                roundNumber = 1, gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            db.eventDao().recordAction(players.take(5).map { EventEntity(gameId = id,
                playerId = it.id, type = "SUB_IN", period = 1, clockSecRemaining = 600, createdAt = it.id) })
            id
        }
        val real = db.eventDao()
        val slow = object : EventDao by real {
            override suspend fun persistRecording(writes: List<suspend () -> Unit>) {
                gate?.await()
                if (failWrites) throw java.io.IOException("Injected disk failure")
                real.persistRecording(writes)
            }
            override suspend fun getEvents(gameId: Long): List<EventEntity> {
                historyReads++
                return real.getEvents(gameId)
            }
        }
        main {
            vm = LiveGameViewModel(LiveGameRepository(slow, db.gameDao(), db.playerDao(), offline()),
                GamesRepository(db.gameDao(), offline()),
                SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), real, db.playerSeasonStatsDao(),
                    offline(), offline(), offline(), offline(), offline()), gameId, players)
            store.put("live", vm)
        }
        await { !vm.saving.value && vm.ui.value.events.size == 5 }
        main { vm.selectPlayer(1) }
    }

    @After fun teardown() {
        main { gate?.complete(Unit); failWrites = false; if (vm.saveFailed.value) vm.retrySaving() }
        await { vm.pendingSaveCount.value == 0 }
        main { store.clear() }
        db.close()
    }

    @Test fun twentyRapidTapsAppearBeforeDiskAndPersistExactlyOnceInOrder() {
        gate = CompletableDeferred()
        main { repeat(20) { vm.addEvent(EventType.AST) }; assertFalse(vm.saving.value) }
        await { vm.ui.value.events.size == 25 }
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        assertEquals(20, vm.pendingSaveCount.value)
        assertEquals(0, historyReads)
        main { gate!!.complete(Unit) }
        await { vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } }
        val saved = runBlocking { db.eventDao().getEvents(gameId) }
        assertEquals(25, saved.size)
        assertEquals(25, saved.map { it.syncKey }.distinct().size)
        assertTrue(saved.zipWithNext().all { (a, b) -> a.createdAt < b.createdAt })
    }

    @Test fun linkedPickersAndFreeThrowsAdvanceImmediatelyWithoutDuplicateConfirmation() {
        gate = CompletableDeferred()
        main {
            vm.addEvent(EventType.TWO_MADE)
            assertNotNull(vm.pendingMadeShot.value)
            vm.confirmMadeShot(2)
            vm.confirmMadeShot(2) // Stale second tap must not add a second basket.
            assertNull(vm.pendingMadeShot.value)
            vm.addEvent(EventType.OPP_TOV)
            vm.chooseTurnoverCause(TurnoverCause.STEAL)
            assertTrue(vm.pendingTurnover.value!!.choosingStealer)
            vm.confirmSteal(3)
            vm.addEvent(EventType.OPP_PF)
            vm.chooseFoulKind(false)
            vm.chooseFoulDrawn(2)
            vm.chooseFreeThrowCount(2)
            vm.recordFreeThrow(true, 0)
            vm.recordFreeThrow(true, 0) // Same attempt cannot be recorded twice.
            vm.recordFreeThrow(true, 1)
            assertNull(vm.pendingFoulFlow.value)
            vm.addEvent(EventType.TWO_MISS)
            vm.confirmBlock(null)
            vm.confirmRebound(null)
            assertNull(vm.pendingRebound.value)
            assertFalse(vm.saving.value)
        }
        await { vm.ui.value.events.size == 16 }
        assertEquals(4, computeTeamScore(vm.ui.value.events))
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        main { gate!!.complete(Unit) }
        await { vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } }
        val saved = runBlocking { db.eventDao().getEvents(gameId) }
        assertEquals(16, saved.size)
        assertNull(runBlocking { db.eventDao().getDraft(gameId) })
        val missed = saved.filter { it.type in setOf("TWO_MISS", "OPP_BLK", "OPP_REB_D") }
        assertEquals(3, missed.size)
        assertEquals(1, missed.map { it.actionGroupId }.distinct().size)
    }

    @Test fun diskFailurePausesQueueAndRetryKeepsBothActions() {
        gate = CompletableDeferred()
        main { vm.addEvent(EventType.AST); vm.addEvent(EventType.STL) }
        failWrites = true
        main { gate!!.complete(Unit) }
        await { vm.saveFailed.value }
        assertTrue(vm.saving.value)
        assertEquals(2, vm.pendingSaveCount.value)
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        main { failWrites = false; vm.retrySaving() }
        await { vm.pendingSaveCount.value == 0 && !vm.saving.value }
        assertEquals(listOf("AST", "STL"), runBlocking { db.eventDao().getEvents(gameId).takeLast(2).map { it.type } })
    }

    @Test fun retryDialogIsAccessibleAboveAnOpenPicker() {
        compose.setContent { BasketballTrackerTheme { LiveRecordingContent(vm, {}) } }
        gate = CompletableDeferred()
        main { vm.addEvent(EventType.OPP_PF) }
        failWrites = true
        main { gate!!.complete(Unit) }
        await { vm.saveFailed.value }
        compose.onNodeWithText("Actions haven't saved yet").assertIsDisplayed()
        main { failWrites = false }
        compose.onNodeWithText("Retry saving").performClick()
        await { vm.pendingSaveCount.value == 0 && !vm.saving.value }
        compose.onNodeWithText("Shooting foul").assertIsEnabled()
        assertNotNull(runBlocking { db.eventDao().getDraft(gameId) })
    }

    @Test fun queuedActionsSurviveLeavingTheGameScreen() {
        gate = CompletableDeferred()
        main { vm.addEvent(EventType.AST); vm.addEvent(EventType.STL); store.clear() }
        main { gate!!.complete(Unit) }
        await { vm.pendingSaveCount.value == 0 }
        assertEquals(listOf("AST", "STL"), runBlocking { db.eventDao().getEvents(gameId).takeLast(2).map { it.type } })
    }

    @Test fun undoWaitsForEarlierQueuedEventsAndRemovesOnlyTheLastAction() {
        gate = CompletableDeferred()
        main { vm.addEvent(EventType.AST); vm.addEvent(EventType.STL); vm.undoLast() }
        assertEquals(5, runBlocking { db.eventDao().getEvents(gameId).size })
        main { gate!!.complete(Unit) }
        await { vm.pendingSaveCount.value == 0 && !vm.saving.value }
        val saved = runBlocking { db.eventDao().getEvents(gameId) }
        assertEquals(6, saved.size)
        assertEquals("AST", saved.last().type)
        await { vm.ui.value.events.size == 6 }
    }

    @Test fun finishWaitsForQueuedEventsAndClosesTheLineupBeforeNavigating() {
        gate = CompletableDeferred()
        var navigated = false
        main { vm.addEvent(EventType.AST); vm.endGame { navigated = true } }
        assertFalse(navigated)
        assertEquals(GameStatus.LIVE, runBlocking { db.gameDao().getById(gameId)!!.status })
        main { gate!!.complete(Unit) }
        await { vm.pendingSaveCount.value == 0 && !vm.saving.value && navigated }
        val saved = runBlocking { db.eventDao().getEvents(gameId) }
        assertEquals(1, saved.count { it.type == "AST" })
        assertEquals(5, saved.count { it.type == "SUB_OUT" })
        assertTrue(computeOnCourtIds(saved.map { it.toDomain() }).isEmpty())
        assertEquals(GameStatus.FINISHED, runBlocking { db.gameDao().getById(gameId)!!.status })
    }

    @Test fun recordingBatchRollsBackAllWritesAndMigrationPreservesEvents() = runBlocking {
        try {
            db.eventDao().persistRecording(listOf(
                { db.eventDao().recordAction(listOf(EventEntity(gameId = gameId, playerId = 1,
                    type = "AST", period = 1, clockSecRemaining = 600, createdAt = 10))) },
                { throw java.io.IOException("Injected failure after insert") }))
            fail("Expected rollback")
        } catch (_: java.io.IOException) { }
        assertEquals(5, db.eventDao().getEvents(gameId).size)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("DROP INDEX index_events_gameId_createdAt")
        MIGRATION_25_26.migrate(sql)
        assertEquals(5, db.eventDao().getEvents(gameId).size)
        sql.query("EXPLAIN QUERY PLAN SELECT MAX(createdAt) FROM events WHERE gameId = $gameId").use {
            assertTrue(it.moveToFirst())
            assertTrue(it.getString(3).contains("index_events_gameId_createdAt"))
        }
    }
}
