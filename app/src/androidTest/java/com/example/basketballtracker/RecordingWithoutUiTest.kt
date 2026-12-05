package com.example.basketballtracker

import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.*
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.LiveGameViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class RecordingWithoutUiTest {
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader,
        arrayOf(T::class.java)) { _, _, _ -> throw java.io.IOException("Offline test") } as T

    private fun exercise(test: suspend (AppDatabase, Long, LiveGameViewModel, ((() -> Unit) -> Unit)) -> Unit) = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, AppDatabase::class.java).build()
        val store = ViewModelStore()
        try {
            val players = (1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) }
            db.playerDao().insertAll(players)
            val game = db.gameDao().insert(GameEntity(opponentName = "Visitors", roundNumber = 1,
                gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            db.eventDao().recordAction(players.take(5).map { EventEntity(gameId = game, playerId = it.id,
                type = "SUB_IN", period = 1, clockSecRemaining = 600, createdAt = 0) })
            lateinit var vm: LiveGameViewModel
            instrumentation.runOnMainSync {
                vm = LiveGameViewModel(LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline()),
                    GamesRepository(db.gameDao(), offline()),
                    SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(), db.playerSeasonStatsDao(),
                        offline(), offline(), offline(), offline(), offline()), game, players)
                store.put("live", vm)
            }
            // Wait for initialization's status write without ever subscribing to vm.ui.
            withTimeout(5000) { db.gameDao().observeGame(game).first { it?.localRevision != 0L } }
            val main: (() -> Unit) -> Unit = { instrumentation.runOnMainSync(it) }
            main { vm.selectPlayer(1) }
            test(db, game, vm, main)
            assertTrue("The UI stream must remain unsubscribed and stale", vm.ui.value.events.isEmpty())
        } finally {
            instrumentation.runOnMainSync { store.clear() }
            db.close()
        }
    }

    private suspend fun saved(vm: LiveGameViewModel) {
        withTimeout(5000) { vm.saving.first { !it } }
    }

    @Test fun explicitClockStateIsIdempotentWithoutRendering() = exercise { db, game, vm, main ->
        main { vm.setClockRunning(true); vm.setClockRunning(true) }
        withTimeout(5000) { db.gameDao().observeGame(game).first { it?.isClockRunning == true } }
        main { vm.setClockRunning(false); vm.setClockRunning(false) }
        withTimeout(5000) { db.gameDao().observeGame(game).first { it?.isClockRunning == false } }
        assertFalse(db.gameDao().getById(game)!!.isClockRunning)
    }

    @Test fun consecutiveActionsUseSavedScoresAndLineupsWithoutRendering() = exercise { db, game, vm, main ->
        repeat(2) {
            main {
                vm.addEvent(EventType.FT_MADE)
                vm.addEvent(EventType.FT_MADE) // A second tap during the active save is ignored.
            }
            saved(vm)
        }
        main { vm.addEvent(EventType.OPP_THREE_MADE) }; saved(vm)
        main { vm.confirmOpponentMadeShot(false) }; saved(vm)
        main { vm.addEvent(EventType.TWO_MADE) }; saved(vm)
        assertEquals(setOf(2L, 3L, 4L, 5L), vm.pendingMadeShot.value!!.eligibleIds)
        main { vm.confirmMadeShot(2) }; saved(vm)
        val scored = db.eventDao().getEvents(game).filter { it.teamScoreAtEvent != null }
        assertEquals(listOf(1, 2, 2, 4), scored.map { it.teamScoreAtEvent })
        assertEquals(3, scored.last().opponentScoreAtEvent)
        main { vm.undoLast() }; saved(vm)
        main { vm.substitute(1, 6) }; saved(vm)
        main { vm.subIn(1) }; saved(vm)
        assertEquals(setOf(2L, 3L, 4L, 5L, 6L), computeOnCourtIds(db.eventDao().getEvents(game).map {
            it.toDomain()
        }))
    }

    @Test fun foulLimitAndFailedFollowUpRemainSafeWithoutRendering() = exercise { db, game, vm, main ->
        repeat(5) { main { vm.addEvent(EventType.PF) }; saved(vm); main { vm.cancelFoulFlow() }; saved(vm) }
        main { vm.addEvent(EventType.FT_MADE) }; saved(vm)
        assertEquals(0, db.eventDao().getEvents(game).count { it.type == "FT_MADE" })
        main { vm.selectPlayer(2); vm.addEvent(EventType.TWO_MISS) }; saved(vm)
        assertNotNull(vm.pendingRebound.value)
        db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_rebound BEFORE INSERT ON events
            WHEN NEW.type = 'REB_OFF' BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""")
        main { vm.confirmRebound(2) }; saved(vm)
        assertNotNull(vm.pendingRebound.value)
        assertNotNull(db.eventDao().getDraft(game))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_rebound")
        main { vm.confirmRebound(2) }; saved(vm)
        assertNull(vm.pendingRebound.value)
        assertNull(db.eventDao().getDraft(game))
        assertEquals(1, db.eventDao().getEvents(game).count { it.type == "REB_OFF" })
    }
}
