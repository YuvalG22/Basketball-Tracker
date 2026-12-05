package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.BasketballApp
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.SyncManager
import com.example.basketballtracker.core.data.db.entities.GameStatus
import com.example.basketballtracker.core.data.remote.RetrofitClient
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Read-only production verification: a fresh database must reconstruct the saved game. */
class ProductionSimulationVerificationTest {
    @Test fun finishedGameRestoresFromProductionWithIdenticalStats() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires -e verifyLiveSimulation true", args.getString("verifyLiveSimulation") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as BasketballApp
        val db = app.database
        val key = args.getString("simulationKey", "live-simulation-20261202-1")!!
        val game = checkNotNull(db.gameDao().getBySyncKey(key))
        assertEquals(GameStatus.FINISHED, game.status)
        assertEquals("SYNCED", game.syncStatus)
        assertEquals(4, game.currentPeriod)
        assertEquals(0, game.clockSecRemaining)
        assertFalse(game.isClockRunning)
        val localEvents = db.eventDao().getEvents(game.id)
        val fresh = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            SyncManager(fresh.gameDao(), fresh.playerDao(), fresh.rosterDao(), fresh.eventDao(),
                fresh.playerSeasonStatsDao(), RetrofitClient.gameApi, RetrofitClient.playerApi,
                RetrofitClient.rosterApi, RetrofitClient.eventApi, RetrofitClient.statsApi, fresh).synchronize()
            val restoredId = checkNotNull(fresh.gameDao().getLocalIdByRemoteId(game.remoteId))
            val restored = checkNotNull(fresh.gameDao().getById(restoredId))
            assertEquals(GameStatus.FINISHED, restored.status)
            assertEquals(game.teamScore, restored.teamScore)
            assertEquals(game.opponentScore, restored.opponentScore)
            assertEquals(game.season, restored.season)
            assertEquals(4, restored.currentPeriod)
            assertEquals(0, restored.clockSecRemaining)
            assertFalse(restored.isClockRunning)
            val restoredEvents = fresh.eventDao().getEvents(restoredId)
            assertEquals(localEvents.size, restoredEvents.size)
            assertEquals(localEvents.map { it.syncKey }.toSet(), restoredEvents.map { it.syncKey }.toSet())
            val remoteByKey = restoredEvents.associateBy { it.syncKey }
            localEvents.forEach { e ->
                val r = remoteByKey.getValue(e.syncKey)
                assertEquals(e.type, r.type)
                assertEquals(e.period, r.period)
                assertEquals(e.clockSecRemaining, r.clockSecRemaining)
                assertEquals(e.actionGroupId, r.actionGroupId)
                assertEquals(e.turnoverCause, r.turnoverCause)
                assertEquals(e.shotX, r.shotX)
                assertEquals(e.shotY, r.shotY)
                assertEquals(e.shotDistance, r.shotDistance)
                assertEquals(e.teamScoreAtEvent, r.teamScoreAtEvent)
                assertEquals(e.opponentScoreAtEvent, r.opponentScoreAtEvent)
            }
            val localBoxes = computeBoxByPlayer(localEvents.map { it.toDomain() }, 600, 4, 0)
            val restoredBoxes = computeBoxByPlayer(restoredEvents.map { it.toDomain() }, 600, 4, 0)
            val roster = db.rosterDao().observeRosterPlayerIds(game.id).first()
            val restoredRoster = fresh.rosterDao().observeRosterPlayerIds(restoredId).first()
            assertEquals(roster.map { db.playerDao().getPlayerById(it)!!.remoteId }.toSet(),
                restoredRoster.map { fresh.playerDao().getPlayerById(it)!!.remoteId }.toSet())
            roster.forEach { player ->
                val playerRemoteId = db.playerDao().getPlayerById(player)!!.remoteId
                val restoredPlayer = fresh.playerDao().getLocalIdByRemoteId(playerRemoteId)!!
                assertEquals(localBoxes[player], restoredBoxes[restoredPlayer]?.copy(playerId = player))
            }
            assertEquals(12_000, restoredBoxes.values.sumOf { it.secondsPlayed })
            assertEquals(5 * (game.teamScore - game.opponentScore), restoredBoxes.values.sumOf { it.plusMinus })
            assertEquals(localEvents.map { it.type }.toSet(), restoredEvents.map { it.type }.toSet())
            val snapshot = RetrofitClient.statsApi.snapshot()
            val deleted = snapshot.events.filter { it.game_remote_id == game.remoteId && it.is_deleted }
            assertEquals(setOf("TWO_MADE", "AST"), deleted.map { it.type }.toSet())
            assertEquals(2, deleted.size)
            val artifactDirectory = args.getString("simulationArtifacts", "live-simulation")!!
            val reportFile = File(context.getExternalFilesDir(null), "$artifactDirectory/report.json")
            val report = JSONObject(reportFile.readText()).put("cloudRestoreVerified", true)
                .put("syncedUndoTombstones", deleted.size).put("restoredPlayerStatsMatch", true)
            reportFile.writeText(report.toString(2))
            println("PRODUCTION_RESTORE_OK gameId=${game.id} score=${game.teamScore}-${game.opponentScore} events=${localEvents.size} playerSeconds=12000 undoTombstones=${deleted.size}")
        } finally { fresh.close() }
    }
}
