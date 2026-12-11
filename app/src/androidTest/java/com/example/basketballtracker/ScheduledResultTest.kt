package com.example.basketballtracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import com.example.basketballtracker.core.data.db.AppDatabase
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.core.data.remote.games.GameApi
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.schedule.ui.ResultEntryDialog
import com.example.basketballtracker.features.schedule.ui.ScheduleScreen
import com.example.basketballtracker.features.summary.ui.GameSummaryContent
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.lang.reflect.Proxy

class ScheduledResultTest {
    @get:Rule val compose = createComposeRule()
    private val fixture = GameEntity(opponentName = "Opponent", roundNumber = 3,
        gameDateEpoch = 1796853600000L, createdAt = 0, season = GameSeason.CURRENT,
        status = GameStatus.SCHEDULED, syncKey = "easycoach:26/27:result", remoteId = "fixture")

    private fun database() = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()

    private fun repository(db: AppDatabase, changed: () -> Unit = {}): GamesRepository {
        val api = Proxy.newProxyInstance(GameApi::class.java.classLoader, arrayOf(GameApi::class.java)) { _, _, _ ->
            error("Result entry must work offline")
        } as GameApi
        return GamesRepository(db.gameDao(), api, onChanged = changed, database = db)
    }

    @Test fun savesAndCorrectsWithoutInventingStats() = runBlocking {
        val db = database()
        var changes = 0
        val repo = repository(db) { changes++ }
        try {
            for (home in listOf(true, false)) {
                val original = fixture.copy(isHomeGame = home, syncKey = "fixture:$home", remoteId = "remote:$home")
                val id = db.gameDao().insert(original)
                repo.saveScheduledResult(id, 81, 74)
                val saved = db.gameDao().getById(id)!!
                assertEquals(original.copy(id = id, teamScore = 81, opponentScore = 74,
                    status = GameStatus.FINISHED, localRevision = 1, mutationKey = saved.mutationKey), saved)
                assertTrue(saved.mutationKey.isNotBlank())
                assertTrue(db.eventDao().getEvents(id).isEmpty())
                assertTrue(db.rosterDao().observeRosterPlayerIds(id).first().isEmpty())
                repo.saveScheduledResult(id, 79, 82)
                val corrected = db.gameDao().getById(id)!!
                assertEquals(79, corrected.teamScore)
                assertEquals(82, corrected.opponentScore)
                assertEquals(2L, corrected.localRevision)
                assertNotEquals(saved.mutationKey, corrected.mutationKey)
            }
            assertEquals(4, changes)
        } finally { db.close() }
    }

    @Test fun rejectsInvalidScoresAndStaleGameStatesWithoutChanges() = runBlocking {
        val db = database()
        val repo = repository(db)
        try {
            val id = db.gameDao().insert(fixture)
            for ((team, opponent) in listOf(-1 to 3, 3 to -1, 0 to 0, 70 to 70)) {
                try { repo.saveScheduledResult(id, team, opponent); fail("Invalid score accepted") }
                catch (_: IllegalArgumentException) { }
            }
            val original = db.gameDao().getById(id)!!
            for (blocked in listOf(original.copy(isDeleted = true), original.copy(status = GameStatus.LIVE))) {
                db.gameDao().update(blocked)
                try { repo.saveScheduledResult(id, 80, 70); fail("Stale game accepted") }
                catch (_: IllegalStateException) { }
                assertEquals(blocked, db.gameDao().getById(id))
            }
            db.gameDao().update(original.copy(status = GameStatus.LIVE))
            db.eventDao().recordAction(listOf(EventEntity(gameId = id, playerId = null,
                type = "OPP_TWO_MADE", period = 1, clockSecRemaining = 500, createdAt = 1)))
            for (status in listOf(GameStatus.SCHEDULED, GameStatus.FINISHED)) {
                db.gameDao().update(original.copy(status = status))
                try { repo.saveScheduledResult(id, 80, 70); fail("Recorded events overwritten") }
                catch (_: IllegalStateException) { }
                assertEquals(original.copy(status = status), db.gameDao().getById(id))
            }
        } finally { db.close() }
    }

    @Test fun dialogValidatesRestoresInputsAndSaves() {
        val db = database()
        val repo = repository(db)
        val id = runBlocking { db.gameDao().insert(fixture) }
        val restoration = StateRestorationTester(compose)
        try {
            restoration.setContent { BasketballTrackerTheme { ResultEntryDialog(fixture.copy(id = id), repo) {} } }
            compose.onNodeWithText("Save result").assertIsNotEnabled()
            compose.onNodeWithText("Afeka score").performTextInput("81")
            for (invalid in listOf("-1", "7.5", "2147483648", "abc")) {
                compose.onNodeWithText("Opponent score").performTextReplacement(invalid)
                compose.onNodeWithText("Save result").assertIsNotEnabled()
            }
            compose.onNodeWithText("Opponent score").performTextReplacement("81")
            compose.onNodeWithText("Save result").assertIsNotEnabled()
            compose.onNodeWithText("Opponent score").performTextReplacement("74")
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("81").assertExists()
            compose.onNodeWithText("74").assertExists()
            compose.onNodeWithText("Save result").assertIsEnabled().performClick()
            compose.waitUntil(5000) { runBlocking { db.gameDao().getById(id)?.status == GameStatus.FINISHED } }
            assertEquals(81, runBlocking { db.gameDao().getById(id)!!.teamScore })
            compose.waitForIdle()
        } finally { db.close() }
    }

    @Test fun resultPersistsWhenDatabaseIsReopened() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "scheduled-result-${java.util.UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val id = open().let { db ->
                try {
                    val id = db.gameDao().insert(fixture)
                    repository(db).saveScheduledResult(id, 81, 74)
                    id
                } finally { db.close() }
            }
            val reopened = open()
            try {
                val saved = reopened.gameDao().getById(id)!!
                assertEquals(81, saved.teamScore)
                assertEquals(74, saved.opponentScore)
                assertEquals(GameStatus.FINISHED, saved.status)
                assertEquals("PENDING", saved.syncStatus)
                assertTrue(reopened.eventDao().getEvents(id).isEmpty())
            } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun scheduleOffersEntryThenPrefilledCorrection() {
        val db = database()
        val repo = repository(db)
        val id = runBlocking { db.gameDao().insert(fixture) }
        try {
            compose.setContent { BasketballTrackerTheme { ScheduleScreen(repo, {}, {}, {}, {}) } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Enter result").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Enter result").performClick()
            compose.onNodeWithText("Afeka score").performTextInput("81")
            compose.onNodeWithText("Opponent score").performTextInput("74")
            compose.onNodeWithText("Save result").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Edit result").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Edit result").performClick()
            compose.onNodeWithText("81").assertExists()
            compose.onNodeWithText("74").assertExists()
            compose.onNodeWithText("Opponent score").performTextReplacement("83")
            compose.onNodeWithText("Save result").performClick()
            compose.waitUntil(5000) { runBlocking { db.gameDao().getById(id)?.opponentScore == 83 } }
            compose.waitForIdle()
        } finally { db.close() }
    }

    @Test fun saveFailureKeepsInputsAndCancelDoesNotWrite() {
        val db = database()
        var closed = false
        try {
            compose.setContent { BasketballTrackerTheme { ResultEntryDialog(fixture.copy(id = 999), repository(db)) { closed = true } } }
            compose.onNodeWithText("Afeka score").performTextInput("80")
            compose.onNodeWithText("Opponent score").performTextInput("70")
            compose.onNodeWithText("Save result").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Could not save", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("80").assertExists()
            compose.onNodeWithText("70").assertExists()
            compose.onNodeWithText("Cancel").performClick()
            assertTrue(closed)
            assertTrue(runBlocking { db.gameDao().observeAllGames().first().isEmpty() })
        } finally { db.close() }
    }

    @Test fun resultSummaryShowsScoreWithoutStatTables() {
        val state = boxScorePreviewState().copy(game = fixture.copy(status = GameStatus.FINISHED),
            events = emptyList(), teamScore = 81, opponentScore = 74, quarterScores = emptyList())
        compose.setContent { BasketballTrackerTheme { GameSummaryContent(state, {}) } }
        compose.onNodeWithText("81").assertExists()
        compose.onNodeWithText("74").assertExists()
        compose.onNodeWithText("No stats recorded for this game").assertExists()
        compose.onNodeWithText("Jordan Williams").assertDoesNotExist()
    }
}
