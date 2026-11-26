package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.core.data.remote.games.GameApi
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class GameStartersPersistenceTest {
    private class Setup(val db: AppDatabase, val scheduled: Boolean, val ids: List<Long>, val original: GameEntity?) {
        var syncRequests = 0
        private val offline = Proxy.newProxyInstance(GameApi::class.java.classLoader, arrayOf(GameApi::class.java)) { _, _, _ ->
            error("Starting a game must work offline")
        } as GameApi
        val repo = GamesRepository(db.gameDao(), offline, { syncRequests++ }, db)

        suspend fun start(roster: List<Long> = ids, starters: List<Long> = ids.take(5), length: Int = 480): Long =
            if (scheduled) repo.startScheduledGame(original!!.id, roster, starters, length)
            else repo.createGame("Visitors", true, 3, 1234, length, false, null, null, roster, starters, "draft-key")

        suspend fun assertNothingSaved() {
            assertEquals(original, db.gameDao().getBySyncKey(if (scheduled) "fixture-key" else "draft-key"))
            assertTrue(db.eventDao().getPendingEvents().isEmpty())
            assertTrue(db.rosterDao().getPendingRoster().isEmpty())
            assertEquals(0, syncRequests)
        }
    }

    private suspend fun bothFlows(test: suspend Setup.() -> Unit) {
        for (scheduled in listOf(false, true)) {
            val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
                AppDatabase::class.java).build()
            try {
                val ids = (1..6).map { db.playerDao().insert(PlayerEntity(name = "Player $it", number = it)) }
                val original = if (scheduled) {
                    val fixture = GameEntity(opponentName = "Visitors", isHomeGame = true, roundNumber = 3,
                        gameDateEpoch = 1234, createdAt = 123, status = GameStatus.SCHEDULED,
                        syncKey = "fixture-key", syncStatus = "SYNCED", remoteId = "fixture")
                    fixture.copy(id = db.gameDao().insert(fixture))
                } else null
                Setup(db, scheduled, ids, original).test()
            } finally { db.close() }
        }
    }

    @Test fun startsHaveFiveOrdinaryActionsAndSupportMinutesSubstitutionAndUndo() = runBlocking {
        bothFlows {
            val before = System.currentTimeMillis()
            val id = start()
            val game = db.gameDao().getById(id)!!
            val events = db.eventDao().getEvents(id)
            assertEquals(1, syncRequests)
            assertEquals(GameStatus.LIVE, game.status)
            assertEquals(1, game.currentPeriod)
            assertEquals(480, game.quarterLengthSec)
            assertEquals(480, game.clockSecRemaining)
            assertFalse(game.isClockRunning)
            assertNull(game.lastClockStartedAt)
            assertEquals(0, game.teamScore)
            assertEquals(0, game.opponentScore)
            assertEquals("PENDING", game.syncStatus)
            assertEquals(ids.toSet(), db.rosterDao().observeRosterPlayerIds(id).first().toSet())
            assertEquals(5, events.size)
            assertEquals(ids.take(5), events.map { it.playerId })
            assertTrue(events.all { it.type == "SUB_IN" && it.period == 1 && it.clockSecRemaining == 480 })
            assertTrue(events.all { it.id > 0 && it.createdAt >= before && it.syncStatus == "PENDING" && it.remoteId == null })
            assertTrue(events.all { it.actionGroupId != null && it.syncKey.isNotBlank() })
            assertEquals(5, events.map { it.actionGroupId }.distinct().size)
            assertEquals(5, events.map { it.syncKey }.distinct().size)
            assertTrue(events.zipWithNext().all { (a, b) -> a.createdAt < b.createdAt })
            assertEquals(events, db.eventDao().getPendingEvents())
            val live = events.map { it.toDomain() }
            assertEquals(ids.take(5).toSet(), computeOnCourtIds(live))
            ids.forEach {
                assertEquals(0, computeSecondsPlayedForPlayer(it, live, 480, 1, 480))
                assertEquals(if (it in ids.take(5)) 60 else 0, computeSecondsPlayedForPlayer(it, live, 480, 1, 420))
            }
            val outgoing = ids[4]
            val incoming = ids[5]
            db.eventDao().recordAction(listOf("SUB_OUT" to outgoing, "SUB_IN" to incoming).map { (type, player) ->
                EventEntity(gameId = id, playerId = player, type = type, period = 1,
                    clockSecRemaining = 420, createdAt = System.currentTimeMillis())
            })
            val substituted = db.eventDao().getEvents(id).map { it.toDomain() }
            assertEquals(ids.take(4).toSet() + incoming, computeOnCourtIds(substituted))
            assertEquals(60, computeSecondsPlayedForPlayer(outgoing, substituted, 480, 1, 400))
            assertEquals(20, computeSecondsPlayedForPlayer(incoming, substituted, 480, 1, 400))
            db.eventDao().undoAction(id)
            assertEquals(events, db.eventDao().getEvents(id))
            db.eventDao().undoAction(id)
            assertEquals(ids.take(4).toSet(), computeOnCourtIds(db.eventDao().getEvents(id).map { it.toDomain() }))
            assertEquals("PENDING_DELETE", db.eventDao().getById(events.last().id)!!.syncStatus)
        }
    }

    @Test fun eventFailureRollsBackGameRosterAndEarlierStarterActionsThenRetrySucceeds() = runBlocking {
        bothFlows {
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER fail_starter BEFORE INSERT ON events
                WHEN (SELECT COUNT(*) FROM events WHERE gameId = NEW.gameId) >= 2
                BEGIN SELECT RAISE(ABORT, 'Injected starter failure'); END
            """.trimIndent())
            try { start(); fail("Expected starter insert failure") }
            catch (e: android.database.SQLException) { assertTrue(e.message.orEmpty().contains("Injected starter failure")) }
            assertNothingSaved()
            assertEquals(if (scheduled) 1 else 0, db.gameDao().observeAllGames().first().size)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_starter")
            val id = start()
            assertEquals(5, db.eventDao().getEvents(id).size)
            assertEquals(6, db.rosterDao().observeRosterPlayerIds(id).first().size)
            assertEquals(1, syncRequests)
        }
    }

    @Test fun invalidStartersAndUnavailableRosterPlayersCannotStartEitherFlow() = runBlocking {
        bothFlows {
            val outside = db.playerDao().insert(PlayerEntity(name = "Outside roster", number = 99))
            val invalidStarters = listOf(emptyList(), ids.take(4), ids, ids.take(4) + ids[0], ids.take(4) + outside)
            for (starters in invalidStarters) {
                try { start(starters = starters); fail("Expected invalid starters: $starters") }
                catch (_: IllegalArgumentException) { }
                assertNothingSaved()
            }
            for (roster in listOf(ids.take(4), ids + Long.MAX_VALUE)) {
                try { start(roster = roster); fail("Expected invalid roster") }
                catch (_: IllegalArgumentException) { }
                assertNothingSaved()
            }
            try { start(length = 0); fail("Expected invalid quarter length") }
            catch (_: IllegalArgumentException) { }
            assertNothingSaved()
            // Both a deleted starter and a deleted bench player invalidate the roster.
            for (player in listOf(ids.first(), ids.last())) {
                db.playerDao().markDeleted(player)
                try { start(); fail("Expected unavailable roster player") }
                catch (_: IllegalArgumentException) { }
                assertNothingSaved()
                db.playerDao().update(db.playerDao().getPlayerById(player)!!.copy(isDeleted = false))
            }
        }
    }

    @Test fun retriesAfterCommitNeverReplaceRosterClockEventsOrAnUndoneStarter() = runBlocking {
        bothFlows {
            val id = start()
            db.eventDao().undoAction(id)
            val events = db.eventDao().getEvents(id)
            val game = db.gameDao().getById(id)!!.copy(clockSecRemaining = 123, teamScore = 7, isClockRunning = true,
                lastClockStartedAt = 456L)
            db.gameDao().update(game)
            // A retry must short circuit before validating potentially stale setup input.
            assertEquals(id, start(roster = emptyList(), starters = emptyList(), length = 0))
            assertEquals(game, db.gameDao().getById(id))
            assertEquals(events, db.eventDao().getEvents(id))
            assertEquals(ids.toSet(), db.rosterDao().observeRosterPlayerIds(id).first().toSet())
            assertEquals(5, db.eventDao().getPendingEvents().size + db.eventDao().getPendingDeleteEvents().size)
            assertEquals(1, db.gameDao().observeAllGames().first().size)
        }
    }
}
