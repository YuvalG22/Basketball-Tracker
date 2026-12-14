package com.example.basketballtracker

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.basketballtracker.core.data.db.*
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.home.ui.*
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.*
import com.example.basketballtracker.features.newgame.ui.NewGameSetupContent
import com.example.basketballtracker.features.summary.ui.*
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/** Opt-in documentation capture. All basketball data stays in an in-memory DB. */
class ProjectSummaryScreenshotsTest {
    @get:Rule val compose = createComposeRule()
    private inline fun <reified T> offline(): T = Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java)
    ) { _, _, _ -> throw java.io.IOException("Demo game: local recording only.") } as T

    @Test fun captureDocumentation() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("captureSummary") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val store = ViewModelStore()
        val players = listOf("Alex", "Ben", "Chris", "Dan", "Eli", "Finn").mapIndexed { i, name ->
            PlayerEntity(id = i + 1L, name = name, number = i + 1)
        }
        val games = GamesRepository(db.gameDao(), offline(), database = db)
        val live = LiveGameRepository(db.eventDao(), db.gameDao(), db.playerDao(), offline())
        val gameId = runBlocking {
            db.playerDao().insertAll(players)
            games.createGame("Falcons (Demo)", true, 1, System.currentTimeMillis(), 600,
                false, null, null, players.map { it.id }, players.take(5).map { it.id })
        }
        lateinit var vm: LiveGameViewModel
        lateinit var summary: GameSummaryViewModel
        var screen by mutableStateOf("home")
        var editEvents by mutableStateOf<List<LiveEvent>>(emptyList())
        val game = runBlocking { db.gameDao().getById(gameId) }!!
        compose.runOnUiThread {
            vm = LiveGameViewModel(live, games,
                SyncManager(db.gameDao(), db.playerDao(), db.rosterDao(), db.eventDao(),
                    db.playerSeasonStatsDao(), offline(), offline(), offline(), offline(), offline()), gameId, players)
            summary = GameSummaryViewModel(gameId, db, games, live)
            store.put("live", vm); store.put("summary", summary)
        }
        val output = File(context.getExternalFilesDir(null), "project-summary").apply { mkdirs() }
        fun step(action: () -> Unit) {
            compose.runOnIdle(action)
            compose.waitUntil(10000) { !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } }
            compose.waitForIdle()
        }
        fun capture(name: String) {
            compose.waitForIdle()
            // Allow debounce, dialog animation, and window composition to settle.
            Thread.sleep(800)
            instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
                checkNotNull(bitmap)
                File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
        try {
            compose.setContent {
                BasketballTrackerTheme {
                    when (screen) {
                        "home" -> HomeContent(HomeState(loading = false, liveGames = listOf(game)),
                            onSync = {}, onNewGame = {}, onContinue = {}, onGameSummary = {}, onHistory = {})
                        "setup" -> NewGameSetupContent(players, onBack = {}, scheduledGame = game, onSubmit = {})
                        "live", "edit" -> {
                            LiveRecordingContent(vm, {})
                            if (screen == "edit") EventEditDialog(editEvents, players, "Falcons (Demo)", 600,
                                enabled = true, saving = false, error = null, onSave = {}, onDelete = {}, onDismiss = {})
                        }
                        "summary" -> GameSummaryScreen(summary, {})
                    }
                }
            }
            compose.runOnUiThread {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).first()
                    .requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            capture("01-home")
            compose.runOnIdle { screen = "setup" }
            compose.onNodeWithText("Select all").performClick()
            capture("02-roster")
            compose.onNodeWithText("Continue to starters").performClick()
            (1..5).forEach { id ->
                compose.onNodeWithTag("setup-starters").performScrollToNode(hasTestTag("starter-player-$id"))
                compose.onNodeWithTag("starter-player-$id").performClick()
            }
            capture("03-starters")
            step { vm.chooseJumpBall("team") }
            step { vm.setClockRunning(false) }
            compose.runOnIdle { screen = "live" }
            step { vm.adjustClock(-20); vm.selectPlayer(1); vm.addEvent(EventType.TWO_MADE, shotMeta = ShotMeta(7.5f, 3f, 1.425f)) }
            compose.onNodeWithText("Assist?").assertIsDisplayed()
            capture("05-assist")
            step { vm.confirmMadeShot(2) }
            step { vm.adjustClock(-22); vm.addEvent(EventType.OPP_THREE_MADE, shotMeta = ShotMeta(7.5f, 9f, 7.425f)) }
            step { vm.confirmOpponentMadeShot(false) }
            step { vm.adjustClock(-18); vm.selectPlayer(3); vm.addEvent(EventType.TWO_MISS, shotMeta = ShotMeta(5f, 3f, 2f)) }
            compose.onNodeWithText("Rebound?").assertIsDisplayed()
            capture("06-rebound")
            step { vm.confirmRebound(4) }
            step { vm.adjustClock(-15); vm.selectPlayer(2); vm.addEvent(EventType.THREE_MADE, shotMeta = ShotMeta(7.5f, 9f, 7.425f)) }
            step { vm.confirmMadeShot(1) }
            capture("04-live")
            step { vm.adjustClock(-12); vm.addEvent(EventType.OPP_TOV) }
            capture("07-turnover")
            step { vm.chooseTurnoverCause(TurnoverCause.STEAL) }
            step { vm.confirmSteal(2) }
            step { vm.adjustClock(-20); vm.addEvent(EventType.OPP_PF) }
            step { vm.chooseFoulKind(true) }
            step { vm.chooseFoulDrawn(2) }
            step { vm.chooseFreeThrowCount(2) }
            step { vm.recordFreeThrow(true, 0) }
            capture("08-free-throws")
            step { vm.recordFreeThrow(false, 1) }
            step { vm.confirmRebound(4) }
            val basket = vm.ui.value.events.first { it.type == EventType.TWO_MADE }
            compose.runOnIdle {
                editEvents = vm.ui.value.events.filter { it.actionGroupId == basket.actionGroupId }
                screen = "edit"
            }
            capture("09-edit")
            compose.runOnIdle { screen = "live" }
            step { vm.adjustClock(-120); vm.substitute(1, 6) }
            step { vm.endGame() }
            compose.runOnIdle { screen = "summary" }
            compose.waitUntil(10000) { !summary.uiState.value.isLoading }
            capture("10-summary")
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(2)
            capture("11-box-score")
            assertEquals(GameStatus.FINISHED, runBlocking { db.gameDao().getById(gameId) }!!.status)
            println("SUMMARY_SCREENSHOTS_OK ${output.absolutePath}")
        } finally {
            compose.runOnUiThread { store.clear() }
            db.close()
        }
    }
}
