package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.dao.GameDao
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.computeOnCourtIds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.lang.reflect.Proxy

class GameEndLineupTest {
    private lateinit var db: AppDatabase
    private var gameId = 0L
    private var notifications = 0
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(T::class.java.classLoader,
        arrayOf(T::class.java)) { _, _, _ -> error("Network is not used") } as T
    private fun repo(dao: GameDao = db.gameDao()) = LiveGameRepository(db.eventDao(), dao,
        db.playerDao(), offline()) { notifications++ }
    private fun event(type: String, player: Long? = null, period: Int = 4, seconds: Int = 300) =
        EventEntity(gameId = gameId, playerId = player, type = type, period = period,
            clockSecRemaining = seconds, createdAt = System.currentTimeMillis())

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        db.playerDao().insertAll((1..6).map { PlayerEntity(id = it.toLong(), name = "Player $it", number = it) })
        gameId = db.gameDao().insert(GameEntity(opponentName = "Visitors", isHomeGame = true,
            roundNumber = 1, gameDateEpoch = 0, createdAt = 0, status = GameStatus.LIVE))
        db.eventDao().recordAction((1L..5L).map { event("SUB_IN", it, 1, 600) })
        db.eventDao().recordAction(listOf(event("TWO_MADE", 2), event("OPP_THREE_MADE")))
        db.eventDao().recordAction(listOf(event("SUB_OUT", 1), event("SUB_IN", 6)))
    }
    @After fun teardown() { db.close() }

    @Test fun finishingAtZeroClosesOnlyCurrentPlayersAndIsIdempotent() = runBlocking {
        val repo = repo()
        repo.finishGame(gameId, 4, 0)
        val saved = db.eventDao().getEvents(gameId)
        val closing = saved.filter { it.type == "SUB_OUT" && it.clockSecRemaining == 0 }
        assertEquals((2L..6L).toSet(), closing.map { it.playerId }.toSet())
        assertEquals(5, closing.size)
        assertTrue(closing.all { it.period == 4 && it.syncStatus == "PENDING" })
        assertEquals(1, closing.map { it.actionGroupId }.distinct().size)
        assertTrue(computeOnCourtIds(saved.map { it.toDomain() }).isEmpty())
        val game = db.gameDao().getById(gameId)!!
        assertEquals(GameStatus.FINISHED, game.status)
        assertEquals(2, game.teamScore); assertEquals(3, game.opponentScore)
        assertEquals(0, game.clockSecRemaining); assertFalse(game.isClockRunning)
        repo.finishGame(gameId, 4, 0)
        assertEquals(saved, db.eventDao().getEvents(gameId))
        assertEquals(1, notifications)
    }

    @Test fun earlyOvertimeFinishUsesTheActualClock() = runBlocking {
        repo().finishGame(gameId, 5, 127)
        val closing = db.eventDao().getEvents(gameId).takeLast(5)
        assertTrue(closing.all { it.type == "SUB_OUT" && it.period == 5 && it.clockSecRemaining == 127 })
        assertEquals(5, db.gameDao().getById(gameId)!!.currentPeriod)
        assertEquals(127, db.gameDao().getById(gameId)!!.clockSecRemaining)
    }

    @Test fun finishingAfterAutomaticQuarterClosureDoesNotDuplicateExits() = runBlocking {
        db.eventDao().recordAction((2L..6L).map { event("SUB_OUT", it, 4, 0) })
        val before = db.eventDao().getEvents(gameId)
        repo().finishGame(gameId, 4, 0)
        assertEquals(before, db.eventDao().getEvents(gameId))
        assertEquals(GameStatus.FINISHED, db.gameDao().getById(gameId)!!.status)
    }

    @Test fun failedFinishRollsBackExitsAndCanBeRetried() = runBlocking {
        val broken = object : GameDao by db.gameDao() {
            override suspend fun finishGame(gameId: Long, teamScore: Int, opponentScore: Int,
                status: String, period: Int?, seconds: Int?) { throw java.io.IOException("Injected failure") }
        }
        val before = db.eventDao().getEvents(gameId)
        try { repo(broken).finishGame(gameId, 4, 0); fail("Expected injected failure") }
        catch (_: java.io.IOException) { }
        assertEquals(before, db.eventDao().getEvents(gameId))
        assertEquals(GameStatus.LIVE, db.gameDao().getById(gameId)!!.status)
        assertEquals(0, notifications)
        repo().finishGame(gameId, 4, 0)
        assertEquals(before.size + 5, db.eventDao().getEvents(gameId).size)
    }
}
