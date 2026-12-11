package com.example.basketballtracker.features.livegame.data

import com.example.basketballtracker.core.data.db.dao.EventDao
import com.example.basketballtracker.core.data.db.dao.GameDao
import com.example.basketballtracker.core.data.db.dao.PlayerDao
import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.core.data.db.entities.GameStatus
import com.example.basketballtracker.core.data.mapper.toUploadDto
import com.example.basketballtracker.core.data.remote.events.EventApi
import com.example.basketballtracker.core.data.remote.events.EventUploadDto
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.EventEdit
import com.example.basketballtracker.features.livegame.domain.toEdit
import com.example.basketballtracker.features.livegame.domain.LiveEvent
import com.example.basketballtracker.features.livegame.domain.ShotMeta
import com.example.basketballtracker.features.livegame.domain.computeOnCourtIds
import com.example.basketballtracker.features.livegame.domain.computeTeamScore
import com.example.basketballtracker.features.livegame.domain.computeOppScore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LiveGameRepository(
    private val eventDao: EventDao,
    private val gameDao: GameDao,
    private val playerDao: PlayerDao,
    private val eventApi: EventApi,
    private val onChanged: () -> Unit = {},

    ) {
    internal fun notifyRecorded() = onChanged()

    internal suspend fun persist(plan: RecordingPlan) {
        eventDao.persistRecording(plan.writes)
    }

    suspend fun getDraft(gameId: Long): String? {
        val plan = currentCoroutineContext()[RecordingPlan]
        return if (plan != null) plan.draft else eventDao.getDraft(gameId)
    }
    suspend fun saveDraft(gameId: Long, payload: String) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan == null) eventDao.saveDraft(gameId, payload) else {
            plan.draft = payload
            plan.writes += { eventDao.saveDraft(gameId, payload) }
        }
    }
    suspend fun clearDraft(gameId: Long) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan == null) eventDao.clearDraft(gameId) else {
            plan.draft = null
            plan.writes += { eventDao.clearDraft(gameId) }
        }
    }
    suspend fun advancePendingAction(gameId: Long, expected: String?, events: List<EventEntity>, next: String?) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan != null) {
            check(plan.draft == expected) { "The action was already advanced." }
            val normalized = plan.append(events)
            plan.draft = next
            plan.writes += { eventDao.advancePendingAction(gameId, expected, normalized, next) }
            return
        }
        eventDao.advancePendingAction(gameId, expected, events, next)
        onChanged()
    }
    suspend fun getEventBySyncKey(syncKey: String): EventEntity? {
        val plan = currentCoroutineContext()[RecordingPlan]
        return if (plan != null) plan.events.firstOrNull { it.syncKey == syncKey }
            else eventDao.getBySyncKey(syncKey)
    }

    suspend fun recordEventWithDraft(event: EventEntity, payload: String) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan != null) {
            val normalized = plan.append(listOf(event)).single()
            plan.draft = payload
            plan.writes += { eventDao.recordEventWithDraft(normalized, payload) }
            return
        }
        eventDao.recordEventWithDraft(event, payload)
        onChanged()
    }

    suspend fun recordFollowUpAndClearDraft(followUp: EventEntity, sourceSyncKey: String, linkAction: Boolean = false) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan != null) {
            val source = checkNotNull(plan.events.firstOrNull { it.syncKey == sourceSyncKey })
            check(plan.draft != null) { "The action was already resolved." }
            val normalized = plan.append(listOf(if (linkAction)
                followUp.copy(actionGroupId = source.actionGroupId) else followUp)).single()
            plan.draft = null
            plan.writes += { eventDao.recordFollowUpAndClearDraft(normalized, sourceSyncKey, linkAction) }
            return
        }
        eventDao.recordFollowUpAndClearDraft(followUp, sourceSyncKey, linkAction)
        onChanged()
    }

    fun observeEventEntities(gameId: Long): Flow<List<EventEntity>> = eventDao.observeEvents(gameId)

    fun observeLiveEvents(gameId: Long): Flow<List<LiveEvent>> =
        observeEventEntities(gameId).map { list -> list.map { it.toDomain() } }

    suspend fun addEvent(
        gameId: Long,
        playerId: Long?,
        assistedByPlayerId: Long? = null,
        type: EventType,
        period: Int,
        clockSecRemaining: Int,
        teamScoreAtEvent: Int? = null,
        opponentScoreAtEvent: Int? = null,
        shotMeta: ShotMeta?
    ) {
        val event = EventEntity(
            gameId = gameId,
            playerId = playerId,
            assistedByPlayerId = assistedByPlayerId,
            type = type.name,
            period = period,
            clockSecRemaining = clockSecRemaining,
            createdAt = System.currentTimeMillis(),
            teamScoreAtEvent = teamScoreAtEvent,
            opponentScoreAtEvent = opponentScoreAtEvent,
            shotX = shotMeta?.x,
            shotY = shotMeta?.y,
            shotDistance = shotMeta?.distance,
            syncStatus = "PENDING"
        )

        recordAction(listOf(event))
    }

    suspend fun recordAction(events: List<EventEntity>) {
        val plan = currentCoroutineContext()[RecordingPlan]
        if (plan != null) {
            val normalized = plan.append(events)
            if (events.any { it.type in setOf("TWO_MADE", "THREE_MADE", "OPP_TWO_MADE", "OPP_THREE_MADE") }) plan.draft = null
            plan.writes += { eventDao.recordAction(normalized) }
            return
        }
        eventDao.recordAction(events)
        onChanged()
    }

    suspend fun deleteEventsByGame(gameId: Long) {
        eventDao.getEvents(gameId).forEach { eventDao.markPendingDelete(it.id) }
        onChanged()
    }

    suspend fun getLiveEventsOnce(gameId: Long): List<LiveEvent> {
        val plan = currentCoroutineContext()[RecordingPlan]
        return (plan?.events ?: eventDao.getEvents(gameId)).map { it.toDomain() }
    }

    /** Close the remaining stints and finish together, including manual/early endings. */
    suspend fun finishGame(gameId: Long, period: Int, seconds: Int) {
        var changed = false
        eventDao.persistRecording(listOf(suspend {
            val game = checkNotNull(gameDao.getById(gameId))
            if (game.status != GameStatus.FINISHED) {
                require(period > 0 && seconds in 0..game.quarterLengthSec)
                val events = eventDao.getEvents(gameId).map { it.toDomain() }
                val createdAt = maxOf(System.currentTimeMillis(), (events.maxOfOrNull { it.createdAt } ?: 0L) + 1)
                eventDao.recordAction(computeOnCourtIds(events).map { playerId ->
                    EventEntity(gameId = gameId, playerId = playerId, type = EventType.SUB_OUT.name,
                        period = period, clockSecRemaining = seconds, createdAt = createdAt)
                })
                gameDao.finishGame(gameId, computeTeamScore(events), computeOppScore(events),
                    GameStatus.FINISHED, period, seconds)
                changed = true
            }
        }))
        if (changed) onChanged()
    }


    suspend fun undoLast(gameId: Long) {
        val lastId = eventDao.getLastEventId(gameId) ?: return
        eventDao.markPendingDelete(lastId)
        onChanged()
    }

    suspend fun deleteAction(gameId: Long, eventId: Long) {
        eventDao.deleteAction(gameId, eventId)
        onChanged()
    }

    suspend fun editAction(gameId: Long, edits: List<EventEdit>, quarterLengthSec: Int) {
        val replacements = edits.filterNot { it.removed }.map { edit ->
            edit.validate(quarterLengthSec)
            val old = eventDao.getById(edit.id) ?: error("Event no longer exists.")
            edit.validateChangesFrom(old.toDomain().toEdit())
            old.copy(type = edit.type.name, playerId = edit.playerId, assistedByPlayerId = edit.assistedByPlayerId,
                period = edit.period, clockSecRemaining = edit.clockSecRemaining,
                shotX = edit.shotX, shotY = edit.shotY, shotDistance = edit.shotDistance, turnoverCause = edit.turnoverCause, possessionTeam = edit.possessionTeam)
        }
        // Statistics count AST events, so adding an assist also creates its linked event.
        val assists = replacements.filter { shot -> shot.type in EventEdit.madeFieldGoals.map { it.name } &&
            shot.assistedByPlayerId != null && replacements.none { it.type == "AST" && it.playerId == shot.assistedByPlayerId }
        }.map { shot -> shot.copy(id = 0, type = "AST", playerId = shot.assistedByPlayerId,
            assistedByPlayerId = null, shotX = null, shotY = null, shotDistance = null,
            sourceOrder = shot.sourceOrder ?: shot.id) }
        eventDao.editAction(gameId, replacements, edits.filter { it.removed }.map { it.id }, assists)
        onChanged()
    }

    suspend fun undoLastReturning(gameId: Long): LiveEvent? {
        val result = eventDao.undoAction(gameId)?.toDomain()
        onChanged()
        return result
    }
}

internal fun EventEntity.toDomain() = LiveEvent(
    syncStatus = syncStatus,
    id = id,
    actionGroupId = actionGroupId,
    turnoverCause = turnoverCause,
    possessionTeam = possessionTeam, freeThrowNumber = freeThrowNumber,
    freeThrowTotal = freeThrowTotal, foulKind = foulKind,
    sourceOrder = sourceOrder ?: id,
    orderKey = remoteId ?: id.toString().padStart(20, '0'),
    gameId = gameId,
    playerId = playerId,
    assistedByPlayerId = assistedByPlayerId,
    type = EventType.valueOf(type),
    period = period,
    clockSecRemaining = clockSecRemaining,
    createdAt = createdAt,
    teamScoreAtEvent = teamScoreAtEvent,
    opponentScoreAtEvent = opponentScoreAtEvent,
    shotX = shotX,
    shotY = shotY,
    shotDistance = shotDistance,
)
