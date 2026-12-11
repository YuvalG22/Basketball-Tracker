package com.example.basketballtracker.features.livegame.ui

import com.example.basketballtracker.utils.englishTeamName
import com.google.gson.Gson
import com.google.gson.JsonParser
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.basketballtracker.core.data.db.SyncManager
import com.example.basketballtracker.core.data.db.SyncPendingChanges
import com.example.basketballtracker.core.data.db.entities.GameStatus
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.games.data.GamesRepository
import com.example.basketballtracker.features.livegame.data.LiveGameRepository
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.features.livegame.data.RecordingPlan
import com.example.basketballtracker.features.livegame.data.OrderedSaveQueue
import com.example.basketballtracker.features.livegame.data.toDomain
import kotlinx.coroutines.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PendingMadeShot(
    val type: EventType,
    val playerId: Long?,
    val shotMeta: ShotMeta?,
    val period: Int,
    val clockSecRemaining: Int,
    val eligibleIds: Set<Long>
)

data class PendingRebound(
    val missSyncKey: String,
    val opponentMiss: Boolean,
    val eligibleIds: Set<Long>,
    val blockAvailable: Boolean = false,
    val choosingBlocker: Boolean = false
)

data class PendingFoulDrawn(
    val foulSyncKey: String,
    val period: Int,
    val clockSecRemaining: Int,
    val eligibleIds: Set<Long>
)

enum class FoulStage { RECIPIENT, KIND, DRAWN, COUNT, SHOOTER, ATTEMPT }
data class PendingFoulFlow(
    val flowKind: String = "FOUL_V1",
    val technical: Boolean = false,
    val foulSyncKey: String,
    val opponentFoul: Boolean,
    val period: Int,
    val clockSecRemaining: Int,
    val stage: FoulStage = FoulStage.KIND,
    val shooting: Boolean = false,
    val drawnPlayerId: Long? = null,
    val shooterId: Long? = null,
    val attempts: Int = 0,
    val completed: Int = 0
)

data class LiveUiState(
    val gameId: Long,
    val players: List<PlayerEntity>,
    val opponentName: String = "",
    val isHomeGame: Boolean = false,
    val roundNumber: Int = 0,
    val gameDateEpoch: Long = 0L,
    val plusMinusById: Map<Long, Int> = emptyMap(),
    val selectedPlayerId: Long? = null,
    val clock: GameClock,
    val events: List<LiveEvent> = emptyList(),
    val secondsPlayedById: Map<Long, Int> = emptyMap(),
    val possession: String? = null,
    val needsJumpBall: Boolean = false,
    val needsLegacyPossession: Boolean = false,
    val isEnded: Boolean = false
)

class LiveGameViewModel(
    private val repo: LiveGameRepository,
    private val gamesRepo: GamesRepository,
    private val syncManager: SyncManager,
    gameId: Long,
    players: List<PlayerEntity>,
    val quarterLengthSec: Int = 600
) : ViewModel() {

    private val _pendingMadeShot = MutableStateFlow<PendingMadeShot?>(null)
    val pendingMadeShot: StateFlow<PendingMadeShot?> = _pendingMadeShot.asStateFlow()

    private val _pendingRebound = MutableStateFlow<PendingRebound?>(null)
    val pendingRebound: StateFlow<PendingRebound?> = _pendingRebound.asStateFlow()
    private val _pendingFoulDrawn = MutableStateFlow<PendingFoulDrawn?>(null)
    val pendingFoulDrawn: StateFlow<PendingFoulDrawn?> = _pendingFoulDrawn.asStateFlow()
    private val _pendingFoulFlow = MutableStateFlow<PendingFoulFlow?>(null)
    val pendingFoulFlow = _pendingFoulFlow.asStateFlow()
    private val _pendingTurnover = MutableStateFlow<PendingTurnover?>(null)
    val pendingTurnover = _pendingTurnover.asStateFlow()

    private fun hasPendingAction() = _pendingTurnover.value != null || _pendingFoulFlow.value != null || _pendingMadeShot.value != null || _pendingRebound.value != null || _pendingFoulDrawn.value != null

    private val recordingMutex = Mutex()
    private val _saving = MutableStateFlow(true)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private data class EventProjection(
        val stored: List<EventEntity> = emptyList(),
        val pending: List<EventEntity> = emptyList()
    ) {
        val events: List<EventEntity> = (stored + pending).sortedWith(
            compareBy({ it.period }, { -it.clockSecRemaining }, { it.createdAt }))
    }
    private val projection = MutableStateFlow(EventProjection())
    private var draft: String? = null
    private var temporaryId = 0L
    // Disk writes outlive navigation away from this ViewModel; release the scope after draining.
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cleared = false
    private var uploadJob: Job? = null
    private val saveQueue = OrderedSaveQueue(persistenceScope,
        onFailure = {
            _saving.value = true
            _error.value = "Actions are waiting to save on this device. Retry saving before continuing."
        },
        onDrained = {
            _saving.value = false
            uploadJob?.cancel()
            uploadJob = persistenceScope.launch {
                delay(300)
                repo.notifyRecorded()
                uploadSafely()
                if (cleared) persistenceScope.cancel()
            }
        })
    val pendingSaveCount = saveQueue.pending
    val saveFailed = saveQueue.failed

    fun retrySaving() {
        _error.value = null
        saveQueue.retry()
    }

    override fun onCleared() {
        cleared = true
        if (pendingSaveCount.value == 0 && uploadJob?.isActive != true) persistenceScope.cancel()
        super.onCleared()
    }

    private fun commit(block: suspend () -> Unit) {
        if (_saving.value || _base.value.isEnded) return
        val before = _base.value
        val shot = _pendingMadeShot.value
        val rebound = _pendingRebound.value
        val foulDrawn = _pendingFoulDrawn.value
        val foul = _pendingFoulFlow.value
        val turnover = _pendingTurnover.value
        val plan = RecordingPlan(before.gameId, projection.value.events, draft) { --temporaryId }
        // Planning contains no disk/network suspension. The next tap sees this tap's result.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(plan) { block() }
                draft = plan.draft
                projection.update { it.copy(pending = it.pending + plan.additions) }
                saveQueue.enqueue { recordingMutex.withLock { repo.persist(plan) } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                _base.value = before
                _pendingMadeShot.value = shot
                _pendingRebound.value = rebound
                _pendingFoulDrawn.value = foulDrawn
                _pendingFoulFlow.value = foul
                _pendingTurnover.value = turnover
                _error.value = "Could not record action. Please check the lineup and try again."
            }
        }
    }

    /** Editing/undo use durable IDs and run only after earlier recording writes. */
    private fun commitPersisted(block: suspend () -> Unit) {
        if (_saving.value || _base.value.isEnded) return
        _saving.value = true
        var applied = false
        saveQueue.enqueue {
            if (!applied) {
                recordingMutex.withLock { block() }
                applied = true
            }
            // Refresh before unlocking so undo/edit can never revive an old preview.
            val stored = repo.observeEventEntities(_base.value.gameId).first()
            projection.value = EventProjection(stored)
        }
    }

    private suspend fun persistRecordingClock(gameId: Long, period: Int, seconds: Int) {
        val write: suspend () -> Unit = { gamesRepo.updateLiveState(gameId, period, seconds, false, null) }
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan == null) write() else plan.writes += write
    }

    private fun event(type: EventType, player: Long?, period: Int, seconds: Int) = EventEntity(
        gameId = _base.value.gameId, playerId = player, type = type.name,
        period = period, clockSecRemaining = seconds, createdAt = System.currentTimeMillis())

    private suspend fun uploadSafely(publishClock: Boolean = false) {
        try { syncManager.syncPending(); syncManager.publishLiveClock(_base.value.gameId, publishClock) }
        catch (e: CancellationException) { throw e }
        catch (_: SyncPendingChanges) { /* Next scheduled pass includes these writes. */ }
        catch (e: Exception) { _error.value = e.message ?: "Saved locally. Cloud sync will retry." }
    }
    private var lastLiveSyncAt = 0L

    private val _base = MutableStateFlow(
        LiveUiState(
            gameId = gameId,
            players = players,
            clock = GameClock(
                period = 1,
                secRemaining = quarterLengthSec,
                isRunning = false
            )
        )
    )

    val ui: StateFlow<LiveUiState> =
        combine(
            _base,
            projection,
            gamesRepo.observeGame(gameId)
        ) { base, eventProjection, game ->
            val events = eventProjection.events.map { it.toDomain() }

            val seconds = computeSecondsPlayedByPlayer(
                events = events,
                quarterLengthSec = quarterLengthSec,
                currentPeriod = base.clock.period,
                currentClockSecRemaining = base.clock.secRemaining
            )

            base.copy(
                possession = computePossession(events, base.clock.period),
                needsJumpBall = !base.isEnded && (base.clock.period == 1 || base.clock.period > 4) &&
                    events.none { it.period == base.clock.period && it.type == EventType.JUMP_BALL },
                needsLegacyPossession = !base.isEnded &&
                    events.none { it.period == 1 && it.type == EventType.JUMP_BALL } &&
                    (base.clock.period > 1 || events.any { it.type !in setOf(EventType.SUB_IN, EventType.SUB_OUT, EventType.PERIOD_START) }),
                events = events,
                secondsPlayedById = seconds,
                plusMinusById = computePlusMinusByPlayer(events),
                opponentName = game?.let { englishTeamName(it.opponentName) } ?: base.opponentName,
                roundNumber = game?.roundNumber ?: base.roundNumber,
                gameDateEpoch = game?.gameDateEpoch ?: base.gameDateEpoch,
                isHomeGame = game?.isHomeGame ?: base.isHomeGame
            )
        }.flowOn(Dispatchers.Default).stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            _base.value
        )

    init {
        viewModelScope.launch {
            repo.observeEventEntities(gameId).collect { stored ->
                val keys = stored.mapTo(hashSetOf()) { it.syncKey }
                projection.update { EventProjection(stored, it.pending.filterNot { event -> event.syncKey in keys }) }
            }
        }
        restoreLiveGameState()

        viewModelScope.launch {
            if (gamesRepo.getById(_base.value.gameId)?.status != GameStatus.FINISHED)
                gamesRepo.updateGameStatus(_base.value.gameId, GameStatus.LIVE)
            uploadSafely()
        }

        observeRemoteGame()
        startClockLoop()
    }

    private fun restoreLiveGameState() {
        viewModelScope.launch {
            val game = gamesRepo.getById(_base.value.gameId) ?: return@launch
            projection.value = EventProjection(repo.observeEventEntities(game.id).first())
            draft = repo.getDraft(game.id)

            val now = System.currentTimeMillis()

            val elapsedSeconds =
                if (game.isClockRunning && game.lastClockStartedAt != null) {
                    ((now - game.lastClockStartedAt) / 1000).coerceAtLeast(0).toInt()
                } else {
                    0
                }

            val restoredSeconds =
                (game.clockSecRemaining - elapsedSeconds).coerceAtLeast(0)

            _base.update {
                it.copy(
                    isEnded = game.status == GameStatus.FINISHED,
                    opponentName = englishTeamName(game.opponentName),
                    roundNumber = game.roundNumber,
                    gameDateEpoch = game.gameDateEpoch,
                    isHomeGame = game.isHomeGame,
                    clock = GameClock(
                        period = game.currentPeriod,
                        secRemaining = restoredSeconds,
                        isRunning = game.isClockRunning && restoredSeconds > 0 &&
                            projection.value.events.any { it.type == EventType.JUMP_BALL.name && it.period == 1 }
                    )
                )
            }

            if (game.status != GameStatus.FINISHED) {
                draft?.let { payload ->
                    val draft = JsonParser.parseString(payload).asJsonObject
                    if (draft.get("flowKind")?.asString == "TURNOVER_V1") {
                        val turnover = Gson().fromJson(payload, PendingTurnover::class.java)
                        if (turnover.opponentTurnover || _base.value.players.any { it.id == turnover.playerId })
                            _pendingTurnover.value = turnover
                        else repo.clearDraft(game.id)
                    } else if (draft.has("flowKind")) {
                        val flow = Gson().fromJson(payload, PendingFoulFlow::class.java)
                        val foul = repo.getEventBySyncKey(flow.foulSyncKey)
                        if (flow.flowKind == "FOUL_V1" && ((flow.technical && flow.stage == FoulStage.RECIPIENT) ||
                            (foul != null && foul.gameId == game.id && foul.syncStatus !in listOf("PENDING_DELETE", "DELETED")))) {
                            _pendingFoulFlow.value = flow
                            _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
                        } else repo.clearDraft(game.id)
                    } else if (draft.has("foulSyncKey")) {
                        val foulDrawn = Gson().fromJson(payload, PendingFoulDrawn::class.java)
                        val foul = repo.getEventBySyncKey(foulDrawn.foulSyncKey)
                        if (foul != null && foul.gameId == game.id && foul.syncStatus !in listOf("PENDING_DELETE", "DELETED"))
                            _pendingFoulDrawn.value = foulDrawn
                        else repo.clearDraft(game.id)
                    } else if (draft.has("missSyncKey")) {
                        val rebound = Gson().fromJson(payload, PendingRebound::class.java)
                        val miss = repo.getEventBySyncKey(rebound.missSyncKey)
                        if (miss != null && miss.gameId == game.id && miss.syncStatus !in listOf("PENDING_DELETE", "DELETED")) {
                            val restored = if (!draft.has("blockAvailable")) rebound.copy(
                                blockAvailable = miss.type in setOf("TWO_MISS", "THREE_MISS", "OPP_TWO_MISS", "OPP_THREE_MISS")) else rebound
                            if (restored != rebound) repo.saveDraft(game.id, Gson().toJson(restored))
                            _pendingRebound.value = restored
                        } else repo.clearDraft(game.id)
                    } else _pendingMadeShot.value = Gson().fromJson(payload, PendingMadeShot::class.java)
                }
                persistClock()
            }
            draft = repo.getDraft(game.id)
            _saving.value = false
        }
    }

    private fun startClockLoop() {
        viewModelScope.launch {
            while (true) {
                delay(1000)

                var shouldEndQuarter = false
                var shouldPersist = false

                _base.update { s ->
                    val c = s.clock

                    if (!c.isRunning) return@update s

                    shouldPersist = true

                    if (c.secRemaining <= 1) {
                        shouldEndQuarter = true

                        return@update s.copy(
                            clock = c.copy(
                                isRunning = false,
                                secRemaining = 0
                            )
                        )
                    }

                    s.copy(
                        clock = c.copy(
                            secRemaining = c.secRemaining - 1
                        )
                    )
                }

                if ((shouldPersist || !_base.value.isEnded) && System.currentTimeMillis() - lastLiveSyncAt >= 5_000) {
                    // Keep paused feed contact alive without creating another unchanged local revision.
                    if (shouldPersist) persistClock(immediate = false)
                    else syncLiveStateThrottled(immediate = false)
                }

                if (shouldEndQuarter) {
                    endQuarterAuto()
                }
            }
        }
    }

    private fun persistClock(immediate: Boolean = true) {
        val snap = _base.value
        val clock = snap.clock

        viewModelScope.launch {
            gamesRepo.updateLiveState(
                gameId = snap.gameId,
                period = clock.period,
                secRemaining = clock.secRemaining,
                isRunning = clock.isRunning,
                lastStartedAt =
                    if (clock.isRunning) System.currentTimeMillis()
                    else null
            )
            syncLiveStateThrottled(immediate)
        }

    }

    fun updatePlayers(players: List<PlayerEntity>) {
        _base.update { it.copy(players = players) }
    }

    private fun observeRemoteGame() {
        viewModelScope.launch {
            var lastVersion = -1L
            gamesRepo.observeGame(_base.value.gameId).filterNotNull().collect { game ->
                if (game.isDeleted) {
                    _base.update { it.copy(isEnded = true, clock = it.clock.copy(isRunning = false)) }
                    _error.value = "This game was deleted on another device. Local actions are kept."
                } else if (game.syncStatus == "SYNCED" && game.serverVersion > lastVersion &&
                    pendingSaveCount.value == 0 && !hasPendingAction()) {
                    lastVersion = game.serverVersion
                    val elapsed = if (game.isClockRunning && game.lastClockStartedAt != null)
                        ((System.currentTimeMillis() - game.lastClockStartedAt) / 1000).coerceAtLeast(0).toInt() else 0
                    val seconds = (game.clockSecRemaining - elapsed).coerceAtLeast(0)
                    _base.update { it.copy(isEnded = game.status == GameStatus.FINISHED,
                        clock = GameClock(game.currentPeriod, seconds, game.isClockRunning && seconds > 0)) }
                }
            }
        }
    }

    fun selectPlayer(id: Long) {
        _base.update { it.copy(selectedPlayerId = id) }
    }

    fun chooseJumpBall(team: String, legacyCurrent: String? = null) {
        if (hasPendingAction() || team !in setOf("team", "opponent") ||
            (legacyCurrent != null && legacyCurrent !in setOf("team", "opponent"))) return
        commit {
            val snap = _base.value
            val legacy = legacyCurrent != null
            val events = repo.getLiveEventsOnce(snap.gameId)
            val jumpPeriod = if (legacy) 1 else snap.clock.period
            check(events.none { it.period == jumpPeriod && it.type == EventType.JUMP_BALL })
            val jump = event(EventType.JUMP_BALL, null, jumpPeriod,
                if (legacy) quarterLengthSec else snap.clock.secRemaining).copy(possessionTeam = team)
            val award = if (legacy) event(EventType.POSSESSION_AWARD, null, snap.clock.period,
                snap.clock.secRemaining).copy(possessionTeam = legacyCurrent) else null
            repo.recordAction(listOfNotNull(jump, award))
            if (!legacy) {
                _base.update { it.copy(clock = it.clock.copy(isRunning = it.clock.secRemaining > 0)) }
                val clock = _base.value.clock
                val plan = currentCoroutineContext()[RecordingPlan]!!
                val at = System.currentTimeMillis()
                plan.writes += { gamesRepo.updateLiveState(snap.gameId, clock.period, clock.secRemaining, clock.isRunning, at) }
            }
        }
    }

    fun flipPossession() {
        if (hasPendingAction()) return
        commit {
            val snap = _base.value
            val current = computePossession(repo.getLiveEventsOnce(snap.gameId), snap.clock.period) ?: return@commit
            repo.recordAction(listOf(event(EventType.POSSESSION_AWARD, null, snap.clock.period,
                snap.clock.secRemaining).copy(possessionTeam = otherTeam(current))))
        }
    }

    fun pauseForOutOfBounds() {
        if (_pendingRebound.value == null) return
        commit {
            _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
            val snap = _base.value
            persistRecordingClock(snap.gameId, snap.clock.period, snap.clock.secRemaining)
        }
    }

    fun awardOutOfBounds(team: String) {
        val pending = _pendingRebound.value ?: return
        if (team !in setOf("team", "opponent")) return
        commit {
            val snap = _base.value
            repo.recordFollowUpAndClearDraft(event(EventType.POSSESSION_AWARD, null,
                snap.clock.period, snap.clock.secRemaining).copy(possessionTeam = team), pending.missSyncKey, linkAction = true)
            _pendingRebound.value = null
            _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
            persistRecordingClock(snap.gameId, snap.clock.period, snap.clock.secRemaining)
        }
    }

    fun chooseOffensiveFoul() {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.KIND) return
        advanceFoul(flow, null) {
            val foul = checkNotNull(repo.getEventBySyncKey(flow.foulSyncKey))
            listOf(event(if (flow.opponentFoul) EventType.OPP_TOV else EventType.TOV,
                foul.playerId, flow.period, flow.clockSecRemaining).copy(actionGroupId = foul.actionGroupId,
                turnoverCause = "OFFENSIVE_FOUL", foulKind = "OFFENSIVE"))
        }
    }

    fun toggleClock() {
        setClockRunning(!_base.value.clock.isRunning)
    }

    fun setClockRunning(running: Boolean) {
        if (_base.value.isEnded || _saving.value || hasPendingAction() ||
            _base.value.clock.isRunning == running ||
            (running && (ui.value.needsJumpBall || ui.value.needsLegacyPossession))) return
        _base.update {
            it.copy(
                clock = it.clock.copy(
                    isRunning = running
                )
            )
        }

        persistClock()
    }

    fun resetQuarter() {
        _base.update {
            it.copy(
                clock = it.clock.copy(
                    secRemaining = quarterLengthSec,
                    isRunning = false
                )
            )
        }

        persistClock()
    }

    fun nextQuarter() {
        if (hasPendingAction() || _base.value.clock.isRunning) return
        commit {
            val old = _base.value.clock
            repo.recordAction(listOf(event(EventType.PERIOD_END, null, old.period, old.secRemaining),
                event(EventType.PERIOD_START, null, old.period + 1, quarterLengthSec)))
            _base.update { it.copy(clock = GameClock(old.period + 1, quarterLengthSec, false)) }
            persistRecordingClock(_base.value.gameId, old.period + 1, quarterLengthSec)
        }
    }

    fun addEvent(
        type: EventType,
        playerIdOverride: Long? = null,
        noPlayer: Boolean = false,
        shotMeta: ShotMeta? = null,
    ) {
        val snap = _base.value
        if (snap.isEnded || _saving.value || hasPendingAction()) return

        val pid: Long? = when {
            type.isOpponentEvent() -> null
            noPlayer -> null
            playerIdOverride != null -> playerIdOverride
            else -> snap.selectedPlayerId
        }

        if (!type.isOpponentEvent() && !noPlayer && type.requiresPlayer() && pid == null) {
            return
        }

        if (type == EventType.TOV || type == EventType.OPP_TOV) {
            startTurnover(type.isOpponentEvent(), pid)
            return
        }
        if (type == EventType.PF || type == EventType.OPP_PF) {
            startFoul(type, pid)
            return
        }
        commit {
            val currentEvents = repo.getLiveEventsOnce(snap.gameId)
            if (type.requiresPlayer() && pid != null && currentEvents.count { it.playerId == pid && it.type.isPersonalFoul() } >= 5) return@commit
            if ((type == EventType.PF || type == EventType.OPP_PF) && snap.clock.isRunning) {
                _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
                persistClock()
            }
            if (((type == EventType.TWO_MADE || type == EventType.THREE_MADE) && pid != null) ||
                type == EventType.OPP_TWO_MADE || type == EventType.OPP_THREE_MADE) {
                val draft = PendingMadeShot(
                    type = type,
                    playerId = pid,
                    shotMeta = shotMeta,
                    period = snap.clock.period,
                    clockSecRemaining = snap.clock.secRemaining,
                    eligibleIds = if (pid == null) emptySet() else computeOnCourtIds(currentEvents) - pid
                )
                repo.saveDraft(snap.gameId, Gson().toJson(draft))
                _pendingMadeShot.value = draft
                return@commit
            }

            val teamNow = computeTeamScore(currentEvents)
            val oppNow = computeOppScore(currentEvents)

            val (teamAtEvent, oppAtEvent) = when (type) {
                EventType.FT_MADE -> teamNow + 1 to oppNow
                EventType.OPP_TWO_MADE -> teamNow to oppNow + 2
                EventType.OPP_THREE_MADE -> teamNow to oppNow + 3
                EventType.OPP_FT_MADE -> teamNow to oppNow + 1
                else -> teamNow to oppNow
            }

            val shouldAttachScore = type.isScoreEvent() || type.isOpponentEvent()

            if (type.promptsRebound()) {
                val miss = event(type, pid, snap.clock.period, snap.clock.secRemaining).copy(
                    teamScoreAtEvent = if (shouldAttachScore) teamAtEvent else null,
                    opponentScoreAtEvent = if (shouldAttachScore) oppAtEvent else null,
                    shotX = shotMeta?.x, shotY = shotMeta?.y, shotDistance = shotMeta?.distance)
                val rebound = PendingRebound(miss.syncKey, if (type == EventType.OPP_BLK) false else type.isOpponentEvent() || type == EventType.BLK,
                    computeOnCourtIds(currentEvents), blockAvailable = type !in setOf(EventType.BLK, EventType.OPP_BLK))
                repo.recordEventWithDraft(miss, Gson().toJson(rebound))
                _pendingRebound.value = rebound
                return@commit
            }

            repo.addEvent(
                gameId = snap.gameId,
                playerId = pid,
                type = type,
                period = snap.clock.period,
                clockSecRemaining = snap.clock.secRemaining,
                teamScoreAtEvent = if (shouldAttachScore) teamAtEvent else null,
                opponentScoreAtEvent = if (shouldAttachScore) oppAtEvent else null,
                shotMeta = shotMeta,
                assistedByPlayerId = null
            )
        }
    }


    private fun startTurnover(opponent: Boolean, playerId: Long?) {
        val snap = _base.value
        commit {
            val events = repo.getLiveEventsOnce(snap.gameId)
            if (!opponent) require(playerId != null && events.count { it.playerId == playerId && it.type.isPersonalFoul() } < 5)
            val pending = PendingTurnover(opponent, playerId, snap.clock.period, snap.clock.secRemaining,
                computeOnCourtIds(events))
            repo.advancePendingAction(snap.gameId, null, emptyList(), Gson().toJson(pending))
            _pendingTurnover.value = pending
        }
    }

    fun chooseTurnoverCause(cause: TurnoverCause) {
        val pending = _pendingTurnover.value ?: return
        if (pending.choosingStealer) return
        if (cause == TurnoverCause.STEAL && pending.opponentTurnover) {
            updateTurnoverChoice(pending, pending.copy(choosingStealer = true))
        } else finishTurnover(pending, cause, null)
    }

    fun confirmSteal(playerId: Long) {
        val pending = _pendingTurnover.value ?: return
        if (!pending.choosingStealer || !pending.opponentTurnover || playerId !in pending.eligibleIds) return
        finishTurnover(pending, TurnoverCause.STEAL, playerId)
    }

    fun backToTurnoverCause() {
        val pending = _pendingTurnover.value ?: return
        if (pending.choosingStealer) updateTurnoverChoice(pending, pending.copy(choosingStealer = false))
    }

    fun cancelTurnover() {
        val pending = _pendingTurnover.value ?: return
        updateTurnoverChoice(pending, null)
    }

    private fun updateTurnoverChoice(pending: PendingTurnover, next: PendingTurnover?) {
        commit {
            val payload = checkNotNull(repo.getDraft(_base.value.gameId))
            check(Gson().fromJson(payload, PendingTurnover::class.java) == pending)
            repo.advancePendingAction(_base.value.gameId, payload, emptyList(), next?.let { Gson().toJson(it) })
            _pendingTurnover.value = next
        }
    }

    private fun finishTurnover(pending: PendingTurnover, cause: TurnoverCause, stealerId: Long?) {
        commit {
            val gameId = _base.value.gameId
            val payload = checkNotNull(repo.getDraft(gameId))
            check(Gson().fromJson(payload, PendingTurnover::class.java) == pending)
            val events = repo.getLiveEventsOnce(gameId)
            if (stealerId != null) require(stealerId in computeOnCourtIds(events))
            val action = buildTurnoverAction(gameId, pending, cause, stealerId, System.currentTimeMillis(),
                computeTeamScore(events), computeOppScore(events))
            if (cause == TurnoverCause.OUT_OF_BOUNDS) {
                _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
                persistClock()
            }
            repo.advancePendingAction(gameId, payload, action, null)
            _pendingTurnover.value = null
        }
    }

    fun startTechnicalFoul(opponentFoul: Boolean) {
        val snap = _base.value
        if (snap.isEnded || _saving.value || hasPendingAction()) return
        commit {
            _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
            persistRecordingClock(snap.gameId, snap.clock.period, snap.clock.secRemaining)
            val flow = PendingFoulFlow(technical = true, foulSyncKey = "", opponentFoul = opponentFoul,
                period = snap.clock.period, clockSecRemaining = snap.clock.secRemaining, stage = FoulStage.RECIPIENT)
            repo.advancePendingAction(snap.gameId, null, emptyList(), Gson().toJson(flow))
            _pendingFoulFlow.value = flow
        }
    }

    fun chooseTechnicalRecipient(recipient: String, playerId: Long? = null) {
        val flow = _pendingFoulFlow.value ?: return
        if (!flow.technical || flow.stage != FoulStage.RECIPIENT || recipient !in setOf("PLAYER", "BENCH", "COACH")) return
        val type = EventType.valueOf((if (flow.opponentFoul) "OPP_" else "") + "TECH_" + recipient)
        val foul = event(type, if (!flow.opponentFoul && recipient == "PLAYER") playerId else null,
            flow.period, flow.clockSecRemaining)
        advanceFoul(flow, flow.copy(foulSyncKey = foul.syncKey, stage = FoulStage.COUNT)) { events ->
            if (!flow.opponentFoul && recipient == "PLAYER") require(playerId != null && _base.value.players.any { it.id == playerId })
            listOf(foul.copy(teamScoreAtEvent = computeTeamScore(events), opponentScoreAtEvent = computeOppScore(events)))
        }
    }

    private fun startFoul(type: EventType, playerId: Long?) {
        val snap = _base.value
        commit {
            val events = repo.getLiveEventsOnce(snap.gameId)
            if (type == EventType.PF) require(playerId != null && events.count {
                it.playerId == playerId && it.type.isPersonalFoul() } < 5)
            _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
            persistRecordingClock(snap.gameId, snap.clock.period, snap.clock.secRemaining)
            val foul = event(type, playerId, snap.clock.period, snap.clock.secRemaining).copy(
                teamScoreAtEvent = computeTeamScore(events), opponentScoreAtEvent = computeOppScore(events))
            val flow = PendingFoulFlow(foulSyncKey = foul.syncKey, opponentFoul = type == EventType.OPP_PF,
                period = foul.period, clockSecRemaining = foul.clockSecRemaining)
            repo.advancePendingAction(snap.gameId, null, listOf(foul), Gson().toJson(flow))
            _pendingFoulFlow.value = flow
        }
    }

    private fun advanceFoul(flow: PendingFoulFlow, next: PendingFoulFlow?,
        buildEvents: suspend (List<LiveEvent>) -> List<EventEntity> = { emptyList() }) {
        if (_pendingFoulFlow.value != flow) return
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            val foul = repo.getEventBySyncKey(flow.foulSyncKey)
            check((flow.technical && flow.stage == FoulStage.RECIPIENT) ||
                (foul != null && foul.syncStatus !in listOf("PENDING_DELETE", "DELETED")))
            repo.advancePendingAction(_base.value.gameId, Gson().toJson(flow), buildEvents(events), next?.let { Gson().toJson(it) })
            _pendingFoulFlow.value = next
        }
    }

    fun chooseFoulKind(shooting: Boolean) {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.KIND) return
        advanceFoul(flow, flow.copy(shooting = shooting,
            stage = if (flow.opponentFoul) FoulStage.DRAWN else FoulStage.COUNT))
    }

    fun chooseFoulDrawn(playerId: Long?) {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.DRAWN) return
        advanceFoul(flow, flow.copy(drawnPlayerId = playerId, shooterId = playerId, stage = FoulStage.COUNT)) { events ->
            if (playerId == null) emptyList() else {
                require(playerId in computeOnCourtIds(events))
                val foul = repo.getEventBySyncKey(flow.foulSyncKey)!!
                listOf(event(EventType.PF_DRAWN, playerId, flow.period, flow.clockSecRemaining).copy(
                    actionGroupId = foul.actionGroupId, teamScoreAtEvent = computeTeamScore(events),
                    opponentScoreAtEvent = computeOppScore(events)))
            }
        }
    }

    fun chooseFreeThrowCount(count: Int) {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.COUNT || count !in (if (flow.technical) 0..1 else if (flow.shooting) 1..3 else 0..3)) return
        advanceFoul(flow, if (count == 0) null else flow.copy(attempts = count,
            stage = if (flow.opponentFoul && flow.shooterId == null) FoulStage.SHOOTER else FoulStage.ATTEMPT))
    }

    fun changeFreeThrowShooter() {
        val flow = _pendingFoulFlow.value ?: return
        if (!flow.opponentFoul || flow.stage != FoulStage.ATTEMPT || flow.completed != 0) return
        advanceFoul(flow, flow.copy(stage = FoulStage.SHOOTER))
    }

    fun chooseFreeThrowShooter(playerId: Long) {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.SHOOTER) return
        advanceFoul(flow, flow.copy(shooterId = playerId, stage = FoulStage.ATTEMPT)) { events ->
            require(playerId in computeOnCourtIds(events) && events.count {
                it.playerId == playerId && it.type.isPersonalFoul() } < 5)
            emptyList()
        }
    }

    fun recordFreeThrow(made: Boolean, expectedAttempt: Int) {
        val flow = _pendingFoulFlow.value ?: return
        if (flow.stage != FoulStage.ATTEMPT || flow.completed != expectedAttempt) return
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            val ourShot = flow.opponentFoul
            if (ourShot) require(flow.shooterId != null && flow.shooterId in computeOnCourtIds(events) &&
                events.count { it.playerId == flow.shooterId && it.type.isPersonalFoul() } < 5)
            val type = if (ourShot) { if (made) EventType.FT_MADE else EventType.FT_MISS }
                else { if (made) EventType.OPP_FT_MADE else EventType.OPP_FT_MISS }
            val attempt = event(type, if (ourShot) flow.shooterId else null, flow.period, flow.clockSecRemaining).copy(
                freeThrowNumber = flow.completed + 1, freeThrowTotal = flow.attempts,
                teamScoreAtEvent = computeTeamScore(events) + if (ourShot && made) 1 else 0,
                opponentScoreAtEvent = computeOppScore(events) + if (!ourShot && made) 1 else 0)
            val final = flow.completed + 1 == flow.attempts
            val next = if (final) null else flow.copy(completed = flow.completed + 1)
            val rebound = if (final && !made && !flow.technical) PendingRebound(attempt.syncKey, !ourShot, computeOnCourtIds(events)) else null
            val payload = rebound?.let { Gson().toJson(it) } ?: next?.let { Gson().toJson(it) }
            repo.advancePendingAction(_base.value.gameId, Gson().toJson(flow), listOf(attempt), payload)
            _pendingFoulFlow.value = next
            _pendingRebound.value = rebound
        }
    }

    fun cancelFoulFlow() {
        val flow = _pendingFoulFlow.value ?: return
        advanceFoul(flow, null)
    }

    fun confirmMadeShot(assistedByPlayerId: Long?) {
        val pending = _pendingMadeShot.value ?: return
        if (pending.type.isOpponentEvent()) return
        if (assistedByPlayerId != null && assistedByPlayerId !in pending.eligibleIds) return
        saveMadeShot(pending, assistedByPlayerId)
    }

    fun confirmOpponentMadeShot(assisted: Boolean) {
        val pending = _pendingMadeShot.value ?: return
        if (!pending.type.isOpponentEvent()) return
        saveMadeShot(pending, opponentAssisted = assisted)
    }

    private fun saveMadeShot(pending: PendingMadeShot, assistedByPlayerId: Long? = null,
        opponentAssisted: Boolean = false) {
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            val opponent = pending.type.isOpponentEvent()
            require(opponent || (pending.playerId != null &&
                events.count { it.playerId == pending.playerId && it.type.isPersonalFoul() } < 5))
            require(assistedByPlayerId == null || assistedByPlayerId in computeOnCourtIds(events))
            val points = if (pending.type == EventType.THREE_MADE || pending.type == EventType.OPP_THREE_MADE) 3 else 2
            val shot = event(pending.type, pending.playerId, pending.period, pending.clockSecRemaining).copy(
                assistedByPlayerId = assistedByPlayerId,
                teamScoreAtEvent = computeTeamScore(events) + if (opponent) 0 else points,
                opponentScoreAtEvent = computeOppScore(events) + if (opponent) points else 0,
                shotX = pending.shotMeta?.x, shotY = pending.shotMeta?.y, shotDistance = pending.shotMeta?.distance)
            val assist = if (opponentAssisted) event(EventType.OPP_AST, null, pending.period, pending.clockSecRemaining)
                else assistedByPlayerId?.let {
                event(EventType.AST, it, pending.period, pending.clockSecRemaining)
            }
            repo.recordAction(listOfNotNull(shot, assist))
            _pendingMadeShot.value = null
        }
    }

    fun dismissAssistPicker() {
        commit {
            repo.clearDraft(_base.value.gameId)
            _pendingMadeShot.value = null
        }
    }

    fun confirmFoulDrawn(playerId: Long) {
        val pending = _pendingFoulDrawn.value ?: return
        if (playerId !in pending.eligibleIds) return
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            require(playerId in computeOnCourtIds(events))
            val drawn = event(EventType.PF_DRAWN, playerId, pending.period, pending.clockSecRemaining).copy(
                teamScoreAtEvent = computeTeamScore(events),
                opponentScoreAtEvent = computeOppScore(events))
            repo.recordFollowUpAndClearDraft(drawn, pending.foulSyncKey, linkAction = true)
            _pendingFoulDrawn.value = null
        }
    }

    fun dismissFoulDrawnPicker() {
        if (_pendingFoulDrawn.value == null) return
        commit {
            repo.clearDraft(_base.value.gameId)
            _pendingFoulDrawn.value = null
        }
    }

    fun startBlockChoice() {
        val pending = _pendingRebound.value ?: return
        if (!pending.blockAvailable || pending.choosingBlocker) return
        if (!pending.opponentMiss) { confirmBlock(null); return }
        updateReboundChoice(pending, pending.copy(choosingBlocker = true))
    }

    fun cancelBlockChoice() {
        val pending = _pendingRebound.value ?: return
        if (pending.choosingBlocker) updateReboundChoice(pending, pending.copy(choosingBlocker = false))
    }

    private fun updateReboundChoice(pending: PendingRebound, next: PendingRebound) {
        commit {
            val payload = checkNotNull(repo.getDraft(_base.value.gameId))
            check(Gson().fromJson(payload, PendingRebound::class.java) == pending)
            repo.advancePendingAction(_base.value.gameId, payload, emptyList(), Gson().toJson(next))
            _pendingRebound.value = next
        }
    }

    fun confirmBlock(playerId: Long?) {
        val pending = _pendingRebound.value ?: return
        if (!pending.blockAvailable || (pending.opponentMiss && !pending.choosingBlocker)) return
        if (pending.opponentMiss && (playerId == null || playerId !in pending.eligibleIds)) return
        if (!pending.opponentMiss && playerId != null) return
        commit {
            val gameId = _base.value.gameId
            val payload = checkNotNull(repo.getDraft(gameId))
            check(Gson().fromJson(payload, PendingRebound::class.java) == pending)
            val source = checkNotNull(repo.getEventBySyncKey(pending.missSyncKey))
            check(source.gameId == gameId && source.syncStatus !in listOf("PENDING_DELETE", "DELETED"))
            require(source.type in setOf("TWO_MISS", "THREE_MISS", "OPP_TWO_MISS", "OPP_THREE_MISS"))
            val events = repo.getLiveEventsOnce(gameId)
            if (playerId != null) require(playerId in computeOnCourtIds(events))
            val block = event(if (pending.opponentMiss) EventType.BLK else EventType.OPP_BLK,
                playerId, source.period, source.clockSecRemaining).copy(
                actionGroupId = source.actionGroupId,
                teamScoreAtEvent = computeTeamScore(events), opponentScoreAtEvent = computeOppScore(events))
            val next = pending.copy(blockAvailable = false, choosingBlocker = false)
            repo.advancePendingAction(gameId, payload, listOf(block), Gson().toJson(next))
            _pendingRebound.value = next
        }
    }

    fun confirmRebound(playerId: Long?) {
        val pending = _pendingRebound.value ?: return
        if (pending.choosingBlocker) return
        if (playerId != null && playerId !in pending.eligibleIds) return
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            if (playerId != null) require(playerId in computeOnCourtIds(events))
            val type = when {
                playerId != null && pending.opponentMiss -> EventType.REB_DEF
                playerId != null -> EventType.REB_OFF
                pending.opponentMiss -> EventType.OPP_REB_O
                else -> EventType.OPP_REB_D
            }
            val clock = _base.value.clock
            val rebound = event(type, playerId, clock.period, clock.secRemaining).copy(
                teamScoreAtEvent = computeTeamScore(events),
                opponentScoreAtEvent = computeOppScore(events))
            repo.recordFollowUpAndClearDraft(rebound, pending.missSyncKey, linkAction = true)
            _pendingRebound.value = null
        }
    }

    fun dismissReboundPicker(outOfBounds: Boolean = false) {
        if (_pendingRebound.value == null) return
        commit {
            if (outOfBounds) {
                _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
                val snap = _base.value
                persistRecordingClock(snap.gameId, snap.clock.period, snap.clock.secRemaining)
            }
            repo.clearDraft(_base.value.gameId)
            _pendingRebound.value = null
        }
    }

    fun substitute(outgoing: Long?, incoming: Long?) {
        if (hasPendingAction()) return
        commit {
            val events = repo.getLiveEventsOnce(_base.value.gameId)
            val court = computeOnCourtIds(events)
            require(outgoing == null || outgoing in court)
            require(incoming == null || (incoming !in court && _base.value.players.any { it.id == incoming } &&
                events.count { it.playerId == incoming && it.type.isPersonalFoul() } < 5))
            require(court.size - (if (outgoing == null) 0 else 1) + (if (incoming == null) 0 else 1) <= 5)
            val clock = _base.value.clock
            repo.recordAction(listOfNotNull(
                outgoing?.let { event(EventType.SUB_OUT, it, clock.period, clock.secRemaining) },
                incoming?.let { event(EventType.SUB_IN, it, clock.period, clock.secRemaining) }))
            _base.update { it.copy(selectedPlayerId = incoming) }
        }
    }
    fun subIn(playerId: Long) = substitute(null, playerId)
    fun subOut(playerId: Long) = substitute(playerId, null)

    fun undoLast() {
        if (hasPendingAction()) return
        commitPersisted { repo.undoLastReturning(_base.value.gameId) }
    }

    fun deleteAction(eventId: Long) {
        if (hasPendingAction()) return
        commitPersisted { repo.deleteAction(_base.value.gameId, eventId) }
    }

    fun editAction(edits: List<EventEdit>) {
        if (hasPendingAction()) return
        commitPersisted {
            val rosterIds = _base.value.players.map { it.id }.toSet()
            require(edits.all { (it.playerId == null || it.playerId in rosterIds) &&
                (it.assistedByPlayerId == null || it.assistedByPlayerId in rosterIds) })
            repo.editAction(_base.value.gameId, edits, quarterLengthSec)
        }
    }

    fun adjustClock(deltaSeconds: Int) {
        if (_base.value.isEnded || _saving.value || hasPendingAction()) return
        _base.update { s ->
            val newSeconds = (s.clock.secRemaining + deltaSeconds)
                .coerceIn(0, quarterLengthSec)

            s.copy(
                clock = s.clock.copy(
                    secRemaining = newSeconds
                )
            )
        }

        persistClock()
    }

    fun adjustPeriod(delta: Int) {
        if (_base.value.isEnded || _saving.value || hasPendingAction()) return
        _base.update { s ->
            val newPeriod = (s.clock.period + delta)
                .coerceIn(1, 10)

            s.copy(
                clock = s.clock.copy(
                    period = newPeriod
                )
            )
        }

        persistClock()
    }

    fun endGame(onSaved: () -> Unit = {}) {
        if (_base.value.isEnded || _saving.value || hasPendingAction()) return
        val snap = _base.value
        _base.update { it.copy(clock = it.clock.copy(isRunning = false)) }
        commitPersisted {
            repo.finishGame(snap.gameId, snap.clock.period, snap.clock.secRemaining)
            _base.update { it.copy(isEnded = true) }
            onSaved()
        }
    }

    private fun addEventAt(
        type: EventType,
        playerId: Long?,
        period: Int,
        clockSecRemaining: Int,
        shotMeta: ShotMeta?
    ) {
        val snap = _base.value

        viewModelScope.launch {
            repo.addEvent(
                gameId = snap.gameId,
                playerId = playerId,
                type = type,
                period = period,
                clockSecRemaining = clockSecRemaining,
                shotMeta = shotMeta,
                assistedByPlayerId = null
            )
        }
    }

    private fun endQuarterAuto() {
        val snap = _base.value
        val period = snap.clock.period

        commit {
            val onCourt = computeOnCourtIds(repo.getLiveEventsOnce(snap.gameId))
            repo.recordAction(onCourt.map { event(EventType.SUB_OUT, it, period, 0) })
        }

        persistClock()
    }

    private fun syncLiveStateThrottled(immediate: Boolean) {
        val now = System.currentTimeMillis()

        if (_base.value.isEnded || (!immediate && now - lastLiveSyncAt < 5_000)) return

        lastLiveSyncAt = now

        viewModelScope.launch {
            uploadSafely(publishClock = immediate)
        }
    }
}
