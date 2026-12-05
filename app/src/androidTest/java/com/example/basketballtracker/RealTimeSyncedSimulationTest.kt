package com.example.basketballtracker

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.core.data.BasketballApp
import com.example.basketballtracker.core.data.db.SyncPendingChanges
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.core.data.remote.RetrofitClient
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.*
import com.example.basketballtracker.features.summary.ui.*
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.random.Random
import kotlin.math.*
import com.example.basketballtracker.features.livegame.ui.panels.isThreePointShot

/** Explicit opt-in: keeps a real game and uploads it through the production app services. */
class RealTimeSyncedSimulationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun playOnTabletAndVerifyProductionSync() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Requires -e liveSimulation true", args.getString("liveSimulation") == "true")
        val context = instrumentation.targetContext
        val app = context.applicationContext as BasketballApp
        val db = app.database
        val varied = args.getString("simulationMode") == "varied"
        val resumeGameId = args.getString("resumeGameId")?.toLong()
        val seed = args.getString("simulationSeed", "2026120203")!!.toInt()
        val random = Random(seed)
        val opponentAssistRandom = Random(seed xor 0x415354)
        val startedAt = SystemClock.elapsedRealtime()
        val artifacts = File(context.getExternalFilesDir(null),
            args.getString("simulationArtifacts", if (varied) "varied-live-simulation" else "live-simulation")!!).apply { mkdirs() }
        val progress = File(artifacts, "progress.txt")
        progress.writeText("")
        fun log(message: String) {
            val line = "${java.time.Instant.now()} $message"
            progress.appendText("$line\n")
            println(line)
        }
        val runKey = args.getString("simulationKey", "live-simulation-20261202-1")!!
        val store = ViewModelStore()
        var gameId = 0L
        lateinit var vm: LiveGameViewModel
        var vmInitialized = false
        lateinit var view: View
        var summary by mutableStateOf<GameSummaryViewModel?>(null)
        fun synchronize() = runBlocking {
            withTimeout(120_000) {
                while (true) {
                    try { app.syncManager.synchronize(); break }
                    catch (_: SyncPendingChanges) { delay(250) }
                }
            }
        }
        fun settled() {
            compose.waitUntil(10_000) {
                !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size }
            }
            assertFalse("Recording failed: ${vm.error.value}", vm.error.value?.startsWith("Could not") == true)
        }
        fun step(action: () -> Unit) { compose.runOnIdle(action); settled() }
        fun running(value: Boolean) {
            // Let clock persistence and its UI projection agree before deciding to toggle.
            compose.waitUntil(5000) {
                !vm.saving.value && vm.pendingSaveCount.value == 0 && vm.ui.value.events.all { it.id > 0 } && vm.ui.value.clock.isRunning == runBlocking {
                    db.gameDao().getById(gameId)?.isClockRunning
                }
            }
            compose.runOnIdle { vm.setClockRunning(value) }
            settled()
            compose.waitUntil(5000) { vm.ui.value.clock.isRunning == value }
        }
        fun jump(seconds: Int) {
            running(false)
            step { vm.adjustClock(seconds - vm.ui.value.clock.secRemaining) }
            compose.waitUntil(5000) { vm.ui.value.clock.secRemaining == seconds && runBlocking {
                db.gameDao().getById(gameId)?.let { !it.isClockRunning && it.clockSecRemaining == seconds } == true
            } }
            running(true)
            SystemClock.sleep(1100)
        }
        fun screenshot(name: String) {
            compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
                File(artifacts, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        fun courtShot(opponent: Boolean, three: Boolean, made: Boolean, shooter: Long, assist: Long? = null,
            location: Pair<Float, Float>? = null, opponentAssisted: Boolean = false) {
            step { vm.selectPlayer(shooter) }
            compose.waitUntil(5000) {
                vm.ui.value.selectedPlayerId == shooter && compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
            }
            compose.waitForIdle()
            val bounds = compose.onNodeWithTag("live-full-court").fetchSemanticsNode().boundsInRoot
            val x = location?.let { if (opponent) 28f - it.second else it.second }
                ?: if (opponent) { if (three) 18f else 26f } else { if (three) 10f else 2f }
            val y = location?.let { if (opponent) it.first else 15f - it.first } ?: 7.5f
            val before = vm.ui.value.events.map { it.id }.toSet()
            compose.onNodeWithTag("live-full-court").performTouchInput {
                val position = androidx.compose.ui.geometry.Offset(bounds.width * x / 28f, bounds.height * y / 15f)
                if (made) longClick(position, durationMillis = 650) else click(position)
            }
            compose.waitForIdle()
            settled()
            if (made) {
                compose.waitUntil(5000) { vm.pendingMadeShot.value != null }
                if (opponent) {
                    compose.onNodeWithText("Assisted?").assertIsDisplayed()
                    compose.onNodeWithText(if (opponentAssisted) "Yes" else "No", substring = false).performClick()
                    settled()
                } else step { vm.confirmMadeShot(assist) }
            }
            compose.waitUntil(5000) { vm.ui.value.events.any { it.id !in before } }
            val expected = when {
                opponent && three -> if (made) EventType.OPP_THREE_MADE else EventType.OPP_THREE_MISS
                opponent -> if (made) EventType.OPP_TWO_MADE else EventType.OPP_TWO_MISS
                three -> if (made) EventType.THREE_MADE else EventType.THREE_MISS
                else -> if (made) EventType.TWO_MADE else EventType.TWO_MISS
            }
            val recorded = vm.ui.value.events.filter { it.id !in before }
            assertTrue("Court gesture did not record $expected", recorded.any { it.type == expected })
            if (location != null) {
                val shot = recorded.first { it.type == expected }
                assertEquals(location.first, shot.shotX!!, .02f)
                assertEquals(location.second, shot.shotY!!, .02f)
            }
        }
        fun foul(opponent: Boolean, player: Long, andOne: Boolean = false) {
            step { vm.selectPlayer(player); vm.addEvent(if (opponent) EventType.OPP_PF else EventType.PF) }
            assertFalse(vm.ui.value.clock.isRunning)
            step { vm.chooseFoulKind(true) }
            if (opponent) step { vm.chooseFoulDrawn(player) }
            step { vm.chooseFreeThrowCount(if (andOne) 1 else 2) }
            step { vm.recordFreeThrow(true, 0) }
            if (!andOne) {
                step { vm.recordFreeThrow(false, 1) }
                step { vm.confirmRebound(if (opponent) null else player) }
            }
        }
        fun checkpoint(label: String) {
            running(false)
            log("SYNC_BEGIN $label")
            synchronize()
            runBlocking {
                val local = db.gameDao().getById(gameId)!!
                val events = db.eventDao().getEvents(gameId)
                val snapshot = RetrofitClient.statsApi.snapshot()
                val remote = snapshot.games.single { it.id == local.remoteId }
                val remoteEvents = snapshot.events.filter { it.game_remote_id == local.remoteId && !it.is_deleted }
                assertEquals(local.teamScore, remote.team_score)
                assertEquals(local.opponentScore, remote.opponent_score)
                assertEquals(local.currentPeriod, remote.current_period)
                assertEquals(local.clockSecRemaining, remote.clock_sec_remaining)
                assertEquals(local.status, remote.status)
                assertEquals("SYNCED", local.syncStatus)
                assertTrue(events.all { it.syncStatus == "SYNCED" && it.remoteId != null })
                assertEquals(events.map { it.syncKey }.toSet(), remoteEvents.map { it.sync_key }.toSet())
                assertEquals(events.size, remoteEvents.size)
                val byKey = remoteEvents.associateBy { it.sync_key }
                events.forEach { e ->
                    val remoteEvent = byKey.getValue(e.syncKey)
                    assertEquals(e.type, remoteEvent.type)
                    assertEquals(e.period, remoteEvent.period)
                    assertEquals(e.clockSecRemaining, remoteEvent.clock_sec_remaining)
                    assertEquals(e.actionGroupId, remoteEvent.action_group_id)
                    assertEquals(e.turnoverCause, remoteEvent.turnover_cause)
                    assertEquals(e.shotX, remoteEvent.shot_x)
                    assertEquals(e.shotY, remoteEvent.shot_y)
                    assertEquals(e.shotDistance, remoteEvent.shot_distance)
                    assertEquals(e.playerId?.let { db.playerDao().getPlayerById(it)!!.remoteId }, remoteEvent.player_remote_id)
                    assertEquals(e.assistedByPlayerId?.let { db.playerDao().getPlayerById(it)!!.remoteId }, remoteEvent.assisted_by_player_remote_id)
                }
                assertTrue(db.eventDao().getPendingEvents().none { it.gameId == gameId })
                assertTrue(db.eventDao().getPendingDeleteEvents().none { it.gameId == gameId })
                log("SYNC_OK $label gameId=$gameId remoteId=${local.remoteId} score=${local.teamScore}-${local.opponentScore} events=${events.size}")
            }
        }
        try {
            log("PREFLIGHT production cloud connection")
            runBlocking { assertTrue(RetrofitClient.statsApi.capabilities().protocolVersion >= 3) }
            synchronize()
            val players = runBlocking { db.playerDao().currentPlayers() }
                .filter { it.eligibleFor(GameSeason.CURRENT) }.sortedBy { it.number }.take(10)
            check(players.size >= 6) { "Need six active roster players; found ${players.size}" }
            check(resumeGameId != null || runBlocking { db.gameDao().getBySyncKey(runKey) } == null) {
                "This simulation key already exists; its saved game is kept instead of replaying it."
            }
            gameId = resumeGameId ?: runBlocking {
                val games = db.gameDao().observeAllGames().first()
                app.gamesRepo.createGame(args.getString("simulationOpponent")?.replace("%20", " ") ?: if (varied) "Simulation - Coastal Wolves" else "Simulation - Live Falcons", true,
                    (games.maxOfOrNull { it.roundNumber } ?: 0) + 1, System.currentTimeMillis(),
                    600, false, null, null, players.map { it.id }, players.take(5).map { it.id }, runKey)
            }
            val savedGame = runBlocking { db.gameDao().getById(gameId) }!!
            check(!savedGame.isDeleted && savedGame.status == GameStatus.LIVE)
            log("${if (resumeGameId == null) "GAME_CREATED" else "GAME_RESUMED"} id=$gameId roster=${players.size}")
            compose.runOnUiThread {
                vm = LiveGameViewModel(app.liveRepo, app.gamesRepo, app.syncManager, gameId, players)
                vmInitialized = true
                store.put("live-simulation", vm)
            }
            compose.setContent {
                view = LocalView.current
                BasketballTrackerTheme {
                    val summaryVm = summary
                    if (summaryVm == null) LiveRecordingContent(vm, {})
                    else GameSummaryScreen(summaryVm, {})
                }
            }
            compose.waitUntil(10_000) { !vm.saving.value && vm.ui.value.events.size == runBlocking { db.eventDao().getEvents(gameId).size } && vm.ui.value.clock.period == savedGame.currentPeriod }
            if (resumeGameId == null) step { vm.addEvent(EventType.PERIOD_START, noPlayer = true) }
            running(false)
            val pausedRevision = runBlocking { db.gameDao().getById(gameId)!!.localRevision }
            SystemClock.sleep(5500)
            assertEquals("Paused heartbeat must not create a new local clock revision", pausedRevision,
                runBlocking { db.gameDao().getById(gameId)!!.localRevision })
            log("PAUSED_CLOCK_STABLE revision=$pausedRevision")
            var startingQuarter = 1
            if (resumeGameId != null) {
                vm.pendingFoulFlow.value?.let { flow ->
                    check(flow.stage == FoulStage.ATTEMPT) { "Resume requires an attempt-stage saved foul" }
                    for (attempt in flow.completed until flow.attempts) step { vm.recordFreeThrow(true, attempt) }
                    log("RESUMED_FOUL_COMPLETED")
                }
                if (savedGame.currentPeriod == 2 && savedGame.clockSecRemaining <= 15) {
                    checkpoint("Q2 correction before undo (resumed)")
                    val count = vm.ui.value.events.size
                    check(vm.ui.value.events.maxBy { it.createdAt }.type == EventType.AST)
                    step { vm.undoLast() }
                    assertEquals(count - 2, vm.ui.value.events.size)
                    checkpoint("Q2 synced undo (resumed)")
                    jump(1)
                    compose.waitUntil(8000) { !vm.ui.value.clock.isRunning && vm.ui.value.clock.secRemaining == 0 && computeOnCourtIds(vm.ui.value.events).isEmpty() }
                    step { vm.nextQuarter() }
                    checkpoint("Q2 complete (resumed)")
                } else checkpoint("mid-quarter resumed")
                startingQuarter = vm.ui.value.clock.period
            } else checkpoint("tip-off")
            var expectedTeam = computeTeamScore(vm.ui.value.events)
            var expectedOpponent = computeOppScore(vm.ui.value.events)
            if (varied) {
                val locations = listOf(false, true).associateWith { opponent -> vm.ui.value.events.filter {
                    it.shotX != null && it.shotY != null && it.type.isOpponentEvent() == opponent
                }.map { it.shotX!! to it.shotY!! }.toMutableList() }.toMutableMap()
                fun chance(probability: Double) = random.nextDouble() < probability
                fun court() = computeOnCourtIds(vm.ui.value.events).toList()
                fun role(id: Long) = players.indexOfFirst { it.id == id } % 5
                fun weighted(ids: List<Long>, weight: (Long) -> Double): Long {
                    check(ids.isNotEmpty())
                    var draw = random.nextDouble() * ids.sumOf(weight)
                    return ids.firstOrNull { draw -= weight(it); draw <= 0 } ?: ids.last()
                }
                fun shooter(three: Boolean) = weighted(court()) { id ->
                    val weights = if (three) listOf(2.5, 4.0, 2.8, .8, .25) else listOf(2.1, 1.6, 2.3, 2.6, 3.2)
                    weights[role(id)]
                }
                fun rebounder() = weighted(court()) { if (role(it) >= 3) 3.5 else 1.0 }
                fun fouler() = weighted(court().filter { id ->
                    vm.ui.value.events.count { it.playerId == id && it.type.isPersonalFoul() } < 4
                }) { if (role(it) >= 3) 2.0 else 1.0 }
                fun point(opponent: Boolean, three: Boolean): Pair<Pair<Float, Float>, String> {
                    repeat(300) {
                        val zone = if (three) {
                            val draw = random.nextDouble()
                            when {
                                draw < (if (opponent) .12 else .24) -> "left corner"
                                draw < (if (opponent) .27 else .43) -> "right corner"
                                draw < .54 -> "left wing"
                                draw < .82 -> "right wing"
                                else -> "top"
                            }
                        } else {
                            val draw = random.nextDouble()
                            when {
                                draw < (if (opponent) .29 else .49) -> "rim"
                                draw < (if (opponent) .53 else .72) -> "paint"
                                draw < (if (opponent) .71 else .83) -> "left midrange"
                                draw < (if (opponent) .89 else .93) -> "right midrange"
                                else -> "top midrange"
                            }
                        }
                        fun between(a: Double, b: Double) = random.nextDouble(a, b).toFloat()
                        val sample = when (zone) {
                            "left corner" -> between(.18, .70) to between(.8, 2.7)
                            "right corner" -> between(14.30, 14.82) to between(.8, 2.7)
                            "left wing", "right wing" -> {
                                val angle = random.nextDouble(.43, .94) * if (zone == "left wing") -1 else 1
                                val radius = random.nextDouble(7.05, 8.3)
                                (7.5 + radius * sin(angle)).toFloat() to (1.575 + radius * cos(angle)).toFloat()
                            }
                            "top" -> between(5.6, 9.4) to between(8.55, 10.4)
                            "rim" -> between(6.25, 8.75) to between(1.05, 3.0)
                            "paint" -> between(5.4, 9.6) to between(3.1, 4.9)
                            "left midrange" -> between(2.2, 4.5) to between(2.0, 5.8)
                            "right midrange" -> between(10.5, 12.8) to between(2.0, 5.8)
                            else -> between(4.4, 10.6) to between(5.4, 7.5)
                        }
                        if (isThreePointShot(sample.first, sample.second) == three && locations.getValue(opponent).all {
                            hypot(it.first - sample.first, it.second - sample.second) > .15f
                        }) {
                            locations.getValue(opponent).add(sample)
                            return sample to zone
                        }
                    }
                    error("Could not sample a distinct legal shot location")
                }
                fun account(opponent: Boolean, points: Int) {
                    if (opponent) expectedOpponent += points else expectedTeam += points
                }
                fun rotate() {
                    running(false)
                    val boxes = computeBoxByPlayer(vm.ui.value.events, 600, vm.ui.value.clock.period, vm.ui.value.clock.secRemaining)
                    val onCourt = court()
                    val bench = players.map { it.id }.filter { it !in onCourt }
                    val outgoing = weighted(onCourt) { id -> 1.0 + (boxes[id]?.secondsPlayed ?: 0) / 160.0 }
                    val incoming = weighted(bench) { id -> 1.0 / (1.0 + (boxes[id]?.secondsPlayed ?: 0) / 180.0) }
                    step { vm.substitute(outgoing, incoming) }
                }
                fun throws(opponent: Boolean, count: Int, shooterId: Long, technical: Boolean = false): Boolean {
                    var retainedPossession = false
                    step { vm.chooseFreeThrowCount(count) }
                    if (!opponent && vm.pendingFoulFlow.value?.stage == FoulStage.SHOOTER)
                        step { vm.chooseFreeThrowShooter(shooterId) }
                    repeat(count) { attempt ->
                        val made = chance(if (opponent) .67 else .82)
                        step { vm.recordFreeThrow(made, attempt) }
                        if (made) account(opponent, 1)
                        if (attempt == count - 1 && !made && !technical) {
                            // A final missed free throw is live; select the actual winning side.
                            val offensive = chance(if (opponent) .18 else .24)
                            retainedPossession = offensive
                            val ours = if (opponent) !offensive else offensive
                            step { vm.confirmRebound(if (ours) rebounder() else null) }
                        }
                    }
                    return retainedPossession
                }
                fun ordinaryFoul(opponentPossession: Boolean, shooting: Boolean, count: Int, shooterId: Long): Boolean {
                    val foulByOpponent = !opponentPossession
                    val charged = if (foulByOpponent) shooterId else fouler()
                    step { vm.selectPlayer(charged); vm.addEvent(if (foulByOpponent) EventType.OPP_PF else EventType.PF) }
                    step { vm.chooseFoulKind(shooting) }
                    if (foulByOpponent) step { vm.chooseFoulDrawn(shooterId) }
                    return throws(opponentPossession, count, shooterId)
                }
                fun fieldGoal(opponent: Boolean, depth: Int = 0) {
                    if (!vm.ui.value.clock.isRunning) running(true)
                    val three = chance(if (opponent) .48 else .28)
                    val player = shooter(three)
                    val (location, zone) = point(opponent, three)
                    val base = if (three) { if (opponent) .385 else .325 } else when (zone) {
                        "rim" -> if (opponent) .57 else .69
                        "paint" -> if (opponent) .46 else .54
                        else -> if (opponent) .405 else .385
                    }
                    val made = chance((base + random.nextDouble(-.065, .065)).coerceIn(.1, .9))
                    val assist = if (!opponent && made && chance(.68)) weighted(court().filter { it != player }) {
                        if (role(it) <= 1) 3.0 else 1.0
                    } else null
                    courtShot(opponent, three, made, player, assist, location,
                        opponentAssisted = opponent && made && opponentAssistRandom.nextDouble() < .62)
                    if (made) {
                        account(opponent, if (three) 3 else 2)
                        if (!three && chance(.055) && ordinaryFoul(opponent, true, 1, player)) fieldGoal(opponent, depth + 1)
                    } else {
                        if (chance(if (three) .025 else if (opponent) .10 else .065)) {
                            step { vm.startBlockChoice() }
                            if (opponent) step { vm.confirmBlock(rebounder()) }
                        }
                        val offensive = depth < 2 && chance(if (opponent) .19 else .31)
                        val ours = if (opponent) !offensive else offensive
                        step { vm.confirmRebound(if (ours) rebounder() else null) }
                        if (offensive) {
                            if (vm.ui.value.clock.secRemaining > 7) step { vm.adjustClock(-random.nextInt(2, 6)) }
                            fieldGoal(opponent, depth + 1)
                        }
                    }
                }
                val possessionCounts = listOf(38, 43, 39, 42)
                log("VARIED_PLAN seed=$seed possessions=${possessionCounts.sum()} home=paint-first opponent=perimeter-first")
                for (quarter in startingQuarter..4) {
                    if (quarter > 1 && court().isEmpty()) {
                        val starters = players.shuffled(random).take(5)
                        starters.forEach { player -> step { vm.subIn(player.id) } }
                    }
                    log("QUARTER_START Q$quarter")
                    val count = possessionCounts[quarter - 1]
                    val lengths = List(count) { random.nextDouble(8.0, 24.0) }
                    val lengthTotal = lengths.sum()
                    var cumulative = 0.0
                    var opponent = quarter % 2 == 0
                    repeat(count) { index ->
                        cumulative += lengths[index]
                        // Spread independently sampled possession lengths across the quarter.
                        val target = (595 - cumulative / lengthTotal * 580).roundToInt().coerceAtLeast(12)
                        jump(target.coerceAtMost(vm.ui.value.clock.secRemaining))
                        val draw = random.nextDouble()
                        val turnoverRate = if (opponent) .10 else .165
                        val foulRate = if (opponent) .145 else .105
                        when {
                            draw < turnoverRate -> {
                                step { vm.selectPlayer(shooter(false)); vm.addEvent(if (opponent) EventType.OPP_TOV else EventType.TOV) }
                                val cause = when (random.nextInt(100)) {
                                    in 0..60 -> TurnoverCause.STEAL
                                    in 61..85 -> TurnoverCause.OUT_OF_BOUNDS
                                    else -> TurnoverCause.OTHER
                                }
                                step { vm.chooseTurnoverCause(cause) }
                                if (opponent && cause == TurnoverCause.STEAL) step { vm.confirmSteal(shooter(true)) }
                            }
                            draw < turnoverRate + foulRate -> {
                                val shooting = chance(.79)
                                val attempts = if (shooting) { if (chance(.12)) 3 else 2 } else {
                                    val teamFouls = if (opponent) computeTeamFoulsThisPeriod(vm.ui.value.events, gameId, quarter)
                                        else computeOpponentFoulsThisPeriod(vm.ui.value.events, gameId, quarter)
                                    if (teamFouls >= 4) 2 else 0
                                }
                                val retained = ordinaryFoul(opponent, shooting, attempts, shooter(false))
                                if (retained || attempts == 0) fieldGoal(opponent)
                            }
                            else -> fieldGoal(opponent)
                        }
                        if (index > 0 && index % random.nextInt(5, 9) == 0) rotate()
                        // Two uncommon technicals, rather than mirrored technicals every quarter.
                        if ((quarter == 3 && index == 14) || (quarter == 4 && index == 25)) {
                            val againstOpponent = quarter == 3
                            step { vm.startTechnicalFoul(againstOpponent) }
                            step { vm.chooseTechnicalRecipient(if (againstOpponent) "BENCH" else "PLAYER",
                                if (againstOpponent) null else fouler()) }
                            throws(!againstOpponent, 1, shooter(false), technical = true)
                        }
                        if (index == count / 2) {
                            checkpoint("Q$quarter mid-quarter")
                            screenshot("q$quarter-live.png")
                        }
                        opponent = !opponent
                    }
                    running(false)
                    assertEquals(expectedTeam, computeTeamScore(vm.ui.value.events))
                    assertEquals(expectedOpponent, computeOppScore(vm.ui.value.events))
                    if (quarter == 2) {
                        val before = vm.ui.value.events.size
                        val on = court()
                        courtShot(false, false, true, on[0], on[1], point(false, false).first)
                        checkpoint("Q2 correction before undo")
                        step { vm.undoLast() }
                        assertEquals(before, vm.ui.value.events.size)
                        checkpoint("Q2 synced undo")
                    }
                    if (vm.ui.value.clock.secRemaining > 0) jump(1)
                    compose.waitUntil(8000) { !vm.ui.value.clock.isRunning && vm.ui.value.clock.secRemaining == 0 &&
                        computeOnCourtIds(vm.ui.value.events).isEmpty() }
                    if (quarter < 4) step { vm.nextQuarter() }
                    else step { vm.addEvent(EventType.PERIOD_END, noPlayer = true) }
                    checkpoint("Q$quarter complete")
                }
            }
            for (quarter in if (varied) emptyList() else (1..4).toList()) {
                val lineup = if (quarter == 1) players.take(5) else
                    (players.drop((quarter - 1) % players.size) + players.take((quarter - 1) % players.size)).take(5)
                if (quarter > 1) lineup.forEach { player -> step { vm.subIn(player.id) } }
                val p = lineup.map { it.id }
                val bench = players.first { it.id !in p }.id
                log("QUARTER_START Q$quarter")
                jump(570)
                val initial = vm.ui.value.clock.secRemaining
                compose.waitUntil(4000) { vm.ui.value.clock.secRemaining < initial }
                courtShot(false, false, true, p[0], p[1])
                courtShot(true, true, true, p[0], opponentAssisted = true)
                jump(480)
                courtShot(false, false, false, p[2])
                step { vm.confirmRebound(p[3]) }
                courtShot(false, true, true, p[1], p[0])
                jump(390)
                courtShot(true, false, false, p[0])
                step { vm.confirmRebound(null) }
                courtShot(true, false, true, p[0])
                jump(300)
                courtShot(false, true, false, p[4])
                step { vm.startBlockChoice() }
                step { vm.confirmRebound(null) }
                courtShot(true, true, false, p[0])
                step { vm.startBlockChoice() }
                step { vm.confirmBlock(p[4]) }
                step { vm.confirmRebound(p[3]) }
                checkpoint("Q$quarter mid-quarter")
                screenshot("q$quarter-live.png")
                jump(210)
                step { vm.selectPlayer(p[0]); vm.addEvent(EventType.TOV) }
                step { vm.chooseTurnoverCause(TurnoverCause.STEAL) }
                step { vm.addEvent(EventType.OPP_TOV) }
                step { vm.chooseTurnoverCause(TurnoverCause.STEAL) }
                step { vm.confirmSteal(p[1]) }
                jump(150)
                foul(true, p[1])
                foul(false, p[2])
                jump(100)
                running(false)
                step { vm.substitute(p[0], bench) }
                running(true)
                courtShot(false, false, true, bench)
                foul(true, bench, andOne = true)
                if (quarter <= 3) {
                    jump(60)
                    val recipient = listOf("PLAYER", "BENCH", "COACH")[quarter - 1]
                    for (opponent in listOf(false, true)) {
                        step { vm.startTechnicalFoul(opponent) }
                        step { vm.chooseTechnicalRecipient(recipient, if (!opponent && recipient == "PLAYER") p[4] else null) }
                        step { vm.chooseFreeThrowCount(1) }
                        if (opponent) step { vm.chooseFreeThrowShooter(p[1]) }
                        step { vm.recordFreeThrow(true, 0) }
                    }
                }
                jump(20)
                courtShot(false, true, true, bench, p[1])
                courtShot(true, false, true, bench)
                expectedTeam += if (quarter <= 3) 13 else 12
                expectedOpponent += if (quarter <= 3) 9 else 8
                running(false)
                assertEquals(expectedTeam, computeTeamScore(vm.ui.value.events))
                assertEquals(expectedOpponent, computeOppScore(vm.ui.value.events))
                if (quarter == 2) {
                    val before = vm.ui.value.events.size
                    courtShot(false, false, true, bench, p[1])
                    checkpoint("Q2 correction before undo")
                    step { vm.undoLast() }
                    assertEquals(before, vm.ui.value.events.size)
                    checkpoint("Q2 synced undo")
                }
                jump(1)
                compose.waitUntil(8000) { !vm.ui.value.clock.isRunning && vm.ui.value.clock.secRemaining == 0 &&
                    computeOnCourtIds(vm.ui.value.events).isEmpty() }
                if (quarter < 4) step { vm.nextQuarter() }
                else step { vm.addEvent(EventType.PERIOD_END, noPlayer = true) }
                checkpoint("Q$quarter complete")
            }
            step { vm.endGame() }
            checkpoint("FINAL")
            val events = runBlocking { db.eventDao().getEvents(gameId) }.map { it.toDomain() }
            if (!varied) assertEquals(EventType.entries.toSet(), events.map { it.type }.toSet())
            val shots = events.filter { it.shotX != null && it.shotY != null }
            if (varied) {
                assertTrue("Longer game needs more recorded events", events.size > 350)
                val opponentAssists = events.count { it.type == EventType.OPP_AST }
                val opponentMadeShots = events.count { it.type == EventType.OPP_TWO_MADE || it.type == EventType.OPP_THREE_MADE }
                assertTrue("Both opponent assist choices must be exercised", opponentAssists in 1 until opponentMadeShots)
                assertTrue("Expected at least 100 field goal attempts", shots.size >= 100)
                for (opponent in listOf(false, true)) {
                    val teamShots = shots.filter { it.type.isOpponentEvent() == opponent }
                    assertTrue(teamShots.map { it.shotX to it.shotY }.distinct().size >= 40)
                    assertTrue(teamShots.maxOf { it.shotX!! } - teamShots.minOf { it.shotX!! } > 10f)
                    assertTrue(teamShots.maxOf { it.shotY!! } - teamShots.minOf { it.shotY!! } > 6f)
                }
                shots.forEach { shot ->
                    val three = shot.type in setOf(EventType.THREE_MADE, EventType.THREE_MISS, EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS)
                    assertEquals(three, isThreePointShot(shot.shotX!!, shot.shotY!!))
                }
            }
            val boxes = computeBoxByPlayer(events, 600, 4, 0)
            assertEquals(12_000, boxes.values.sumOf { it.secondsPlayed })
            assertEquals(5 * (expectedTeam - expectedOpponent), boxes.values.sumOf { it.plusMinus })
            assertEquals(expectedTeam, boxes.values.sumOf { it.pts })
            assertNull(runBlocking { db.eventDao().getDraft(gameId) })
            compose.runOnUiThread {
                summary = GameSummaryViewModel(gameId, db, app.gamesRepo, app.liveRepo).also { store.put("summary", it) }
            }
            compose.waitUntil(10_000) { summary?.uiState?.value?.isLoading == false }
            screenshot("final-summary.png")
            val game = runBlocking { db.gameDao().getById(gameId) }!!
            File(artifacts, "report.json").writeText(JSONObject().put("gameId", gameId)
                .put("remoteId", game.remoteId).put("name", game.opponentName).put("score", "$expectedTeam-$expectedOpponent")
                .put("status", game.status).put("syncStatus", game.syncStatus).put("eventTypesCovered", events.map { it.type }.distinct().size)
                .put("seed", seed).put("mode", if (varied) "varied" else "coverage")
                .put("durationSeconds", (SystemClock.elapsedRealtime() - startedAt) / 1000)
                .put("eventCount", events.size).put("playerSeconds", 12_000)
                .put("shots", JSONArray(shots.map { shot -> JSONObject().put("type", shot.type.name)
                    .put("playerId", shot.playerId).put("x", shot.shotX).put("y", shot.shotY)
                    .put("period", shot.period).put("clock", shot.clockSecRemaining) }))
                .put("players", JSONArray(players.map { player ->
                    val box = boxes[player.id]
                    JSONObject().put("id", player.id).put("name", player.name).put("seconds", box?.secondsPlayed ?: 0)
                        .put("points", box?.pts ?: 0).put("rebounds", box?.rebTotal ?: 0).put("assists", box?.ast ?: 0)
                        .put("turnovers", box?.tov ?: 0).put("steals", box?.stl ?: 0).put("blocks", box?.blk ?: 0)
                        .put("fouls", box?.pf ?: 0).put("plusMinus", box?.plusMinus ?: 0)
                }))
                .put("eventCounts", JSONObject(events.groupingBy { it.type.name }.eachCount()))
                .put("quarterScores", JSONArray((1..4).map { q -> JSONObject().put("quarter", q)
                    .put("team", computeTeamScore(events.filter { it.period == q }))
                    .put("opponent", computeOppScore(events.filter { it.period == q })) })).toString(2))
            log("SIMULATION_COMPLETE score=$expectedTeam-$expectedOpponent events=${events.size} types=${events.map { it.type }.distinct().size} shots=${shots.size} synced=true")
        } catch (failure: Throwable) {
            log("SIMULATION_FAILED gameId=$gameId ${failure.javaClass.simpleName}: ${failure.message}")
            if (vmInitialized) {
                log("FAILURE_STATE clock=${vm.ui.value.clock} saving=${vm.saving.value} error=${vm.error.value} " +
                    "shot=${vm.pendingMadeShot.value} rebound=${vm.pendingRebound.value} foul=${vm.pendingFoulFlow.value}")
                runCatching { screenshot("failure.png") }
            }
            throw failure
        } finally {
            if (vmInitialized) {
                if (vm.ui.value.clock.isRunning) compose.runOnIdle { vm.toggleClock() }
                compose.runOnUiThread { store.clear() }
            }
            // Keep the app database open and the game persisted for normal app use.
        }
    }
}
