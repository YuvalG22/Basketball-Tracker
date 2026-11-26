package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EventDeletionTest {
    private fun database() = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        AppDatabase::class.java).build()
    private fun game() = GameEntity(opponentName = "Visitors", roundNumber = 1, gameDateEpoch = 0,
        createdAt = 0, status = GameStatus.LIVE)
    private fun event(game: Long, type: String, player: Long? = 1) = EventEntity(gameId = game,
        playerId = player, type = type, period = 1, clockSecRemaining = 500, createdAt = 10)

    @Test fun deleteOlderGroupedScorePreservesLaterActionsAndSurvivesLateSync() = runBlocking {
        val db = database()
        try {
            val game = db.gameDao().insert(game())
            val dao = db.eventDao()
            dao.recordAction(listOf(event(game, "TWO_MADE"), event(game, "AST", 2)))
            val basket = dao.getEvents(game)
            dao.markUploading(basket.map { it.id })
            dao.recordAction(listOf(event(game, "OPP_THREE_MADE", null)))
            val later = dao.getEvents(game).last()
            dao.deleteAction(game, basket.first().id)
            assertEquals(listOf(later), dao.getEvents(game))
            assertEquals(0, db.gameDao().getById(game)!!.teamScore)
            assertEquals(3, db.gameDao().getById(game)!!.opponentScore)
            basket.forEach { dao.markSynced(it.id, "remote-${it.id}") }
            assertEquals(2, dao.getPendingDeleteEvents().size)
            dao.upsertEventsFromCloud(basket.map { it.copy(remoteId = "remote-${it.id}", syncStatus = "SYNCED") })
            dao.deleteAction(game, basket.last().id)
            assertEquals(listOf(later), dao.getEvents(game))
            assertEquals("PENDING", later.toDomain().syncStatus)
        } finally { db.close() }
    }

    @Test fun deletionIsAtomicAndRejectsWrongGameAndClosedGames() = runBlocking {
        val db = database()
        try {
            val game = db.gameDao().insert(game())
            val other = db.gameDao().insert(game())
            val dao = db.eventDao()
            dao.recordAction(listOf(event(game, "TWO_MADE"), event(game, "AST", 2)))
            val before = dao.getEvents(game)
            try { dao.deleteAction(other, before.first().id); fail() } catch (_: IllegalArgumentException) { }
            db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_delete BEFORE UPDATE ON events
                WHEN NEW.type = 'AST' AND NEW.syncStatus = 'PENDING_DELETE'
                BEGIN SELECT RAISE(ABORT, 'Injected failure'); END""")
            try { dao.deleteAction(game, before.first().id); fail() } catch (_: android.database.SQLException) { }
            assertEquals(before, dao.getEvents(game))
            assertEquals(2, db.gameDao().getById(game)!!.teamScore)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_delete")
            db.gameDao().update(db.gameDao().getById(game)!!.copy(status = GameStatus.FINISHED))
            try { dao.deleteAction(game, before.first().id); fail() } catch (_: IllegalStateException) { }
            assertEquals(before, dao.getEvents(game))
        } finally { db.close() }
    }

    @Test fun deletingSwapRecalculatesLineupAndMinutesAndSupportsLegacyAndPeriodEvents() = runBlocking {
        val db = database()
        try {
            val game = db.gameDao().insert(game())
            val dao = db.eventDao()
            dao.recordAction(listOf(event(game, "SUB_IN").copy(clockSecRemaining = 600)))
            dao.recordAction(listOf(event(game, "SUB_OUT"), event(game, "SUB_IN", 2)))
            val swap = dao.getEvents(game).last()
            dao.deleteAction(game, swap.id)
            val live = dao.getEvents(game).map { it.toDomain() }
            assertEquals(setOf(1L), computeOnCourtIds(live))
            assertEquals(200, computeSecondsPlayedForPlayer(1, live, 600, 1, 400))
            assertEquals(0, computeSecondsPlayedForPlayer(2, live, 600, 1, 400))
            val marker = dao.insert(event(game, "PERIOD_END", null).copy(syncStatus = "SYNCED", remoteId = "marker"))
            assertEquals("SYNCED", dao.getById(marker)!!.toDomain().syncStatus)
            dao.deleteAction(game, marker)
            assertEquals("PENDING_DELETE", dao.getById(marker)!!.syncStatus)
            assertEquals(1, dao.getEvents(game).size)
        } finally { db.close() }
    }
}
