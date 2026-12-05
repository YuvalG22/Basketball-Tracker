package com.example.basketballtracker.features.livegame.ui

import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.features.livegame.domain.EventType

enum class TurnoverCause { STEAL, OUT_OF_BOUNDS, OTHER }

data class PendingTurnover(
    val opponentTurnover: Boolean,
    val playerId: Long?,
    val period: Int,
    val clockSecRemaining: Int,
    val eligibleIds: Set<Long>,
    val choosingStealer: Boolean = false,
    val flowKind: String = "TURNOVER_V1"
)

internal fun buildTurnoverAction(
    gameId: Long, pending: PendingTurnover, cause: TurnoverCause, stealerId: Long?,
    createdAt: Long, teamScore: Int, opponentScore: Int
): List<EventEntity> {
    require(pending.opponentTurnover || pending.playerId != null)
    require(if (cause == TurnoverCause.STEAL && pending.opponentTurnover)
        stealerId != null && stealerId in pending.eligibleIds else stealerId == null)
    val turnover = EventEntity(gameId = gameId, playerId = if (pending.opponentTurnover) null else pending.playerId,
        type = if (pending.opponentTurnover) EventType.OPP_TOV.name else EventType.TOV.name,
        period = pending.period, clockSecRemaining = pending.clockSecRemaining, createdAt = createdAt,
        teamScoreAtEvent = teamScore, opponentScoreAtEvent = opponentScore, turnoverCause = cause.name)
    return listOfNotNull(turnover, if (cause == TurnoverCause.STEAL) turnover.copy(
        type = if (pending.opponentTurnover) EventType.STL.name else EventType.OPP_STL.name,
        playerId = stealerId, turnoverCause = null, createdAt = createdAt + 1,
        syncKey = java.util.UUID.randomUUID().toString()) else null)
}
