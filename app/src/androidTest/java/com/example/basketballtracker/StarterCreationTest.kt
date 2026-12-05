package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.core.data.remote.games.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StarterCreationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val api = object : GameApi {
        override suspend fun uploadGame(game: GameUploadDto) = error("Creation must work offline")
        override suspend fun updateGame(remoteId: String, body: GameUploadDto) = error("Offline")
        override suspend fun heartbeat(remoteId: String, body: LiveHeartbeat) = Unit
        override suspend fun updateGameScore(body: GameScoreUpdateDto) = Unit
        override suspend fun getGames(includeDeleted: Boolean) = emptyList<GameRemoteDto>()
        override suspend fun deleteGameFromCloud(remoteId: String) = Unit
    }

    @Test fun startersAreOrdinaryEventsAndRetryDoesNotDuplicateThem() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val roster = (1..6).map { db.playerDao().insert(PlayerEntity(name = "Player $it", number = it)) }
            val starters = roster.take(5)
            var notifications = 0
            val repo = GamesRepository(db.gameDao(), api, { notifications++ }, db)
            val id = repo.createGame("Visitors", true, 1, 0, 480, false, null, null, roster, starters, "opening")
            assertEquals(id, repo.createGame("Visitors", true, 1, 0, 480, false, null, null, roster, starters, "opening"))
            assertEquals(1, notifications)
            assertEquals(roster.toSet(), db.rosterDao().observeRosterPlayerIds(id).first().toSet())
            val events = db.eventDao().getEvents(id)
            assertEquals(starters, events.map { it.playerId })
            assertTrue(events.all { it.type == "SUB_IN" && it.period == 1 && it.clockSecRemaining == 480 && it.syncStatus == "PENDING" })
            assertEquals(5, events.map { it.syncKey }.distinct().size)
            assertEquals(5, events.map { it.actionGroupId }.distinct().size)
            assertTrue(events.zipWithNext().all { (a, b) -> a.createdAt < b.createdAt })
            val live = events.map { it.toDomain() }
            assertEquals(starters.toSet(), computeOnCourtIds(live))
            val seconds = computeSecondsPlayedByPlayer(live, 480, 1, 450)
            starters.forEach { assertEquals(30, seconds[it]) }
            assertFalse(seconds.containsKey(roster.last()))
            db.eventDao().recordAction(listOf(EventEntity(gameId = id, playerId = starters.first(), type = "TWO_MADE",
                period = 1, clockSecRemaining = 450, createdAt = System.currentTimeMillis())))
            val plusMinus = computePlusMinusByPlayer(db.eventDao().getEvents(id).map { it.toDomain() })
            starters.forEach { assertEquals(2, plusMinus[it]) }
            assertFalse(plusMinus.containsKey(roster.last()))
            db.eventDao().undoAction(id) // Undo the score, then one opening sub-in.
            db.eventDao().undoAction(id)
            assertEquals(starters.take(4).toSet(), computeOnCourtIds(db.eventDao().getEvents(id).map { it.toDomain() }))
        } finally { db.close() }
    }

    @Test fun eventFailureRollsBackGameRosterAndEarlierStarters() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val roster = (1..6).map { db.playerDao().insert(PlayerEntity(name = "Player $it", number = it)) }
            var notifications = 0
            val repo = GamesRepository(db.gameDao(), api, { notifications++ }, db)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_starter BEFORE INSERT ON events WHEN NEW.playerId = ${roster[1]} BEGIN SELECT RAISE(ABORT, 'test failure'); END")
            assertTrue(runCatching {
                repo.createGame("Visitors", true, 1, 0, 600, false, null, null, roster, roster.take(5), "retry")
            }.isFailure)
            assertNull(db.gameDao().getBySyncKey("retry"))
            listOf("roster", "events").forEach { table ->
                db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
                    assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
                }
            }
            assertEquals(0, notifications)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_starter")
            val id = repo.createGame("Visitors", true, 1, 0, 600, false, null, null, roster, roster.take(5), "retry")
            assertEquals(5, db.eventDao().getEvents(id).size)
        } finally { db.close() }
    }

    @Test fun invalidLineupsCannotCreateGames() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val roster = (1L..6L).toList()
            val repo = GamesRepository(db.gameDao(), api, database = db)
            listOf(roster.take(4), listOf(1L, 1L, 2L, 3L, 4L), listOf(1L, 2L, 3L, 4L, 99L)).forEachIndexed { i, starters ->
                assertTrue(runCatching {
                    repo.createGame("Visitors", true, 1, 0, 600, false, null, null, roster, starters, "invalid-$i")
                }.exceptionOrNull() is IllegalArgumentException)
                assertNull(db.gameDao().getBySyncKey("invalid-$i"))
            }
        } finally { db.close() }
    }
}
