package com.example.basketballtracker

import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelStore
import com.example.basketballtracker.core.data.BasketballApp
import com.example.basketballtracker.core.data.db.SyncPendingChanges
import com.example.basketballtracker.core.data.db.entities.GameSeason
import com.example.basketballtracker.core.data.db.entities.eligibleFor
import com.example.basketballtracker.core.data.remote.RetrofitClient
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.ui.LiveGameViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Explicit opt-in: creates and soft-deletes only its own clearly labelled test game. */
class ProductionLiveDeletionTest {
    @Test fun deletingOnTabletRemovesGameFromHostedLiveFeed() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires -e liveSimulation true", args.getString("liveSimulation") == "true")
        val context = instrumentation.targetContext
        val app = context.applicationContext as BasketballApp
        suspend fun sync() = withTimeout(120_000) {
            while (true) {
                try { app.syncManager.synchronize(); break }
                catch (_: SyncPendingChanges) { delay(250) }
            }
        }
        fun publicLiveIds(): Set<String> {
            val connection = URL("https://basketball-tracker-api.onrender.com/games/live").openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            return try {
                assertEquals(200, connection.responseCode)
                val games = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                (0 until games.length()).map { games.getJSONObject(it).getString("id") }.toSet()
            } finally { connection.disconnect() }
        }
        sync()
        val players = app.database.playerDao().currentPlayers().filter { it.eligibleFor(GameSeason.CURRENT) }.take(6)
        check(players.size >= 5)
        val round = (app.database.gameDao().observeAllGames().first().maxOfOrNull { it.roundNumber } ?: 0) + 1
        val id = app.gamesRepo.createGame("Simulation - deletion sync check", true, round,
            System.currentTimeMillis(), 600, false, null, null, players.map { it.id },
            players.take(5).map { it.id }, "deletion-check-${UUID.randomUUID()}")
        val store = ViewModelStore()
        try {
            sync()
            val remote = app.database.gameDao().getById(id)!!.remoteId!!
            assertTrue("New live game must appear in the hosted feed", remote in publicLiveIds())
            lateinit var vm: LiveGameViewModel
            instrumentation.runOnMainSync {
                vm = LiveGameViewModel(app.liveRepo, app.gamesRepo, app.syncManager, id, players)
                store.put("free-throw-check", vm)
            }
            suspend fun settled() = withTimeout(15_000) {
                while (vm.saving.value || vm.pendingSaveCount.value != 0 || vm.ui.value.events.any { it.id <= 0 } ||
                    vm.ui.value.events.size != app.database.eventDao().getEvents(id).size) delay(25)
            }
            suspend fun step(action: () -> Unit) {
                instrumentation.runOnMainSync { action() }
                settled()
                assertFalse(vm.error.value?.startsWith("Could not") == true)
            }
            settled()
            val player = players.first().id
            for (opponentFoul in listOf(true, false)) {
                step { vm.selectPlayer(player); vm.addEvent(if (opponentFoul) EventType.OPP_PF else EventType.PF) }
                step { vm.chooseFoulKind(true) }
                if (opponentFoul) step { vm.chooseFoulDrawn(player) }
                step { vm.chooseFreeThrowCount(2) }
                step { vm.recordFreeThrow(true, 0) }
                step { vm.recordFreeThrow(false, 1) }
                step { vm.confirmRebound(if (opponentFoul) null else player) }
            }
            assertNull(app.database.eventDao().getDraft(id))
            instrumentation.runOnMainSync { store.clear() }
            sync()
            val types = RetrofitClient.statsApi.snapshot().events.filter { it.game_remote_id == remote && !it.is_deleted }.map { it.type }.toSet()
            val freeThrows = listOf("FT_MADE", "FT_MISS", "OPP_FT_MADE", "OPP_FT_MISS")
            assertTrue("Hosted free-throw make/miss coverage", types.containsAll(freeThrows))
            app.gamesRepo.deleteGame(id)
            sync()
            assertTrue(app.database.gameDao().getById(id)!!.isDeleted)
            assertFalse("Deleted tablet game must leave the hosted feed", remote in publicLiveIds())
            assertTrue(RetrofitClient.statsApi.snapshot().games.single { it.id == remote }.is_deleted)
            val out = File(context.getExternalFilesDir(null), args.getString("simulationArtifacts", "production-deletion-check")!!).apply { mkdirs() }
            File(out, "deletion-report.json").writeText(JSONObject().put("localId", id).put("remoteId", remote)
                .put("visibleBeforeDelete", true).put("visibleAfterDelete", false).put("serverTombstone", true)
                .put("freeThrowCoverage", JSONArray(freeThrows)).toString(2))
            println("PRODUCTION_DELETION_OK remoteId=$remote visibleBefore=true visibleAfter=false tombstone=true")
        } finally {
            instrumentation.runOnMainSync { store.clear() }
            if (app.database.gameDao().getById(id)?.isDeleted == false) {
                app.gamesRepo.deleteGame(id)
                runCatching { sync() }
            }
        }
    }
}
