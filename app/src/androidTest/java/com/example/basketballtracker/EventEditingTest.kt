package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import com.example.basketballtracker.core.data.remote.events.EventApi
import java.lang.reflect.Proxy

class EventEditingTest {
    private fun repository(db: AppDatabase): LiveGameRepository {
        val offline = Proxy.newProxyInstance(EventApi::class.java.classLoader, arrayOf(EventApi::class.java)) { _, _, _ ->
            error("Unexpected network request")
        } as EventApi
        return LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline)
    }

    @Test fun blockAndReboundCanBeReassignedButCannotChangeTheirTypes() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val game = db.gameDao().insert(GameEntity(opponentName = "Visitors", roundNumber = 1,
                gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            val dao = db.eventDao()
            dao.recordAction(listOf("BLK", "REB_DEF").map { EventEntity(gameId = game, playerId = 1,
                type = it, period = 1, clockSecRemaining = 300, createdAt = 10) })
            val before = dao.getEvents(game)
            val repo = repository(db)
            try {
                repo.editAction(game, before.map { it.toDomain().toEdit().copy(type = EventType.STL) }, 600)
                fail("Changing event type must be rejected")
            } catch (_: IllegalArgumentException) { }
            assertEquals(before, dao.getEvents(game))
            repo.editAction(game, before.map { it.toDomain().toEdit().copy(playerId = 2) }, 600)
            val after = dao.getEvents(game)
            assertEquals(listOf("BLK", "REB_DEF"), after.map { it.type })
            assertEquals(listOf(2L, 2L), after.map { it.playerId })
            assertEquals(before.map { it.clockSecRemaining }, after.map { it.clockSecRemaining })
        } finally { db.close() }
    }

    @Test fun addingAnAssistCreatesAStatEventInTheSameAction() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val game = db.gameDao().insert(GameEntity(opponentName = "Visitors", roundNumber = 1,
                gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            db.eventDao().recordAction(listOf(EventEntity(gameId = game, playerId = 1, type = "TWO_MADE",
                period = 1, clockSecRemaining = 300, createdAt = 10)))
            val shot = db.eventDao().getEvents(game).single()
            repository(db).editAction(game, listOf(shot.toDomain().toEdit().copy(assistedByPlayerId = 2)), 600)
            val events = db.eventDao().getEvents(game)
            assertEquals(listOf("TWO_MADE", "AST"), events.map { it.type })
            assertEquals(2L, events.last().playerId)
            assertEquals(events.first().actionGroupId, events.last().actionGroupId)
            assertEquals(1, computeBoxByPlayer(events.map { it.toDomain() }, 600, 1, 300)[2L]!!.ast)
            assertEquals(2, db.gameDao().getById(game)!!.teamScore)
        } finally { db.close() }
    }
    @Test fun linkedEditRecalculatesScoresPreservesOrderAndSurvivesLateSync() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val game = db.gameDao().insert(GameEntity(opponentName = "Visitors", roundNumber = 1,
                gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            val dao = db.eventDao()
            fun event(type: String, player: Long?) = EventEntity(gameId = game, playerId = player, type = type,
                period = 1, clockSecRemaining = 500, createdAt = 10)
            dao.recordAction(listOf(event("TWO_MADE", 1).copy(assistedByPlayerId = 2), event("AST", 2)))
            val originals = dao.getEvents(game)
            dao.markUploading(originals.map { it.id })
            dao.recordAction(listOf(event("OPP_THREE_MADE", null).copy(clockSecRemaining = 400)))
            val later = dao.getEvents(game).last()
            val repo = repository(db)
            val edits = originals.map { it.toDomain().toEdit() }.map { edit ->
                if (edit.type == EventType.TWO_MADE) edit.withShotLocation(0.5f, 2f).copy(assistedByPlayerId = 3)
                else edit.copy(playerId = 3)
            }
            repo.editAction(game, edits, 600)
            val active = dao.getEvents(game)
            val edited = active.filter { it.id != later.id }
            assertEquals(3, active.size)
            assertEquals(3, db.gameDao().getById(game)!!.teamScore)
            assertEquals(3, db.gameDao().getById(game)!!.opponentScore)
            assertEquals(later, active.last())
            assertEquals(originals.map { it.createdAt }, edited.map { it.createdAt })
            assertEquals(originals.map { it.id }, edited.map { it.sourceOrder })
            assertEquals(1, edited.first().period)
            assertEquals(3L, edited.first().assistedByPlayerId)
            assertEquals(originals.first().actionGroupId, edited.first().actionGroupId)
            assertTrue(edited.all { it.syncStatus == "PENDING" && it.remoteId == null && it.syncKey !in originals.map { e -> e.syncKey } })
            originals.forEach { dao.markSynced(it.id, "remote-${it.id}") }
            assertEquals(2, dao.getPendingDeleteEvents().size)
            dao.upsertEventsFromCloud(originals.map { it.copy(remoteId = "remote-${it.id}", syncStatus = "SYNCED") })
            assertEquals(active, dao.getEvents(game))
            // A stale editor cannot overwrite a newer replacement.
            try { repo.editAction(game, edits, 600); fail("Expected stale edit rejection") } catch (_: IllegalArgumentException) { }
            assertEquals(active, dao.getEvents(game))
            repo.editAction(game, edited.map { it.toDomain().toEdit() }.map {
                if (it.type == EventType.AST) it.copy(removed = true)
                else it.withShotLocation(7.5f, 2f).copy(assistedByPlayerId = null)
            }, 600)
            assertEquals(2, dao.getEvents(game).size)
            assertFalse(dao.getEvents(game).any { it.type == "AST" })
            assertEquals(2, db.gameDao().getById(game)!!.teamScore)
        } finally { db.close() }
    }

    @Test fun editsAreAtomicAndRejectPartialGroupsInvalidDataAndClosedGames() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val game = db.gameDao().insert(GameEntity(opponentName = "Visitors", roundNumber = 1,
                gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
            val dao = db.eventDao()
            dao.recordAction(listOf("TWO_MADE", "AST").mapIndexed { i, type -> EventEntity(gameId = game,
                playerId = i + 1L, type = type, period = 1, clockSecRemaining = 500, createdAt = i.toLong()) })
            val before = dao.getEvents(game)
            val edits = before.map { it.copy(period = 2) }
            try { dao.editAction(game, edits.take(1)); fail() } catch (_: IllegalArgumentException) { }
            db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_edit BEFORE INSERT ON events
                WHEN NEW.type = 'AST' AND NEW.period = 2
                BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""")
            try { dao.editAction(game, edits); fail() } catch (_: android.database.SQLException) { }
            assertEquals(before, dao.getEvents(game))
            assertTrue(dao.getPendingDeleteEvents().isEmpty())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_edit")
            dao.editAction(game, before)
            assertEquals(before, dao.getEvents(game))
            val repo = repository(db)
            try { repo.editAction(game, before.map { it.toDomain().toEdit().copy(clockSecRemaining = 601) }, 600); fail() }
            catch (_: IllegalArgumentException) { }
            db.gameDao().update(db.gameDao().getById(game)!!.copy(status = GameStatus.FINISHED))
            try { dao.editAction(game, edits); fail() } catch (_: IllegalStateException) { }
            assertEquals(before, dao.getEvents(game))
        } finally { db.close() }
    }
}
