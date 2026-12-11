package com.example.basketballtracker.features.livegame.domain

import com.example.basketballtracker.utils.calculateShotDistance

/** User-editable event data. Identity, ordering and sync metadata stay internal. */
data class EventEdit(
    val id: Long,
    val type: EventType,
    val playerId: Long?,
    val assistedByPlayerId: Long?,
    val period: Int,
    val clockSecRemaining: Int,
    val shotX: Float?,
    val shotY: Float?,
    val shotDistance: Float?,
    val turnoverCause: String?,
    val removed: Boolean = false,
    val possessionTeam: String? = null
) {
    fun withShotLocation(x: Float, y: Float): EventEdit {
        require(type in fieldGoals)
        require(x.isFinite() && x in 0f..15f && y.isFinite() && y in 0f..14f)
        val made = type in madeFieldGoals || type in setOf(EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE)
        val three = isThreePointLocation(x, y)
        val locatedType = when {
            type.isOpponentEvent() && three -> if (made) EventType.OPP_THREE_MADE else EventType.OPP_THREE_MISS
            type.isOpponentEvent() -> if (made) EventType.OPP_TWO_MADE else EventType.OPP_TWO_MISS
            three -> if (made) EventType.THREE_MADE else EventType.THREE_MISS
            else -> if (made) EventType.TWO_MADE else EventType.TWO_MISS
        }
        return copy(type = locatedType, shotX = x, shotY = y, shotDistance = calculateShotDistance(x, y))
    }

    fun validateChangesFrom(original: EventEdit) {
        require(period == original.period && clockSecRemaining == original.clockSecRemaining) { "The event time cannot be changed." }
        require(possessionTeam == original.possessionTeam || type in setOf(EventType.JUMP_BALL, EventType.POSSESSION_AWARD))
        val locationChanged = shotX != original.shotX || shotY != original.shotY
        if (original.type in fieldGoals && locationChanged) {
            require(shotX != null && shotY != null)
            val located = original.withShotLocation(shotX, shotY)
            require(type == located.type && shotDistance == located.shotDistance) { "Shot value and distance must follow its location." }
        } else {
            require(type == original.type) { "The event type cannot be changed." }
            require(shotX == original.shotX && shotY == original.shotY && shotDistance == original.shotDistance)
        }
    }

    fun validate(quarterLengthSec: Int) {
        require(period > 0 && clockSecRemaining in 0..quarterLengthSec) { "Enter a valid period and clock." }
        require(possessionTeam == null || possessionTeam in setOf("team", "opponent"))
        require(type !in setOf(EventType.JUMP_BALL, EventType.POSSESSION_AWARD) || possessionTeam != null)
        val needsPlayer = type.requiresPlayer() || type in setOf(EventType.SUB_IN, EventType.SUB_OUT, EventType.TECH_PLAYER)
        require(!needsPlayer || playerId != null) { "Choose a player." }
        require(!type.isOpponentEvent() || playerId == null)
        require(assistedByPlayerId == null || (type in madeFieldGoals && assistedByPlayerId != playerId)) {
            "An assist needs a made basket and a different player."
        }
        require((shotX == null) == (shotY == null)) { "Enter both shot coordinates or leave both empty." }
        require(shotX == null || (shotX.isFinite() && shotX in 0f..15f)) { "Shot X must be between 0 and 15." }
        require(shotY == null || (shotY.isFinite() && shotY in 0f..14f)) { "Shot Y must be between 0 and 14." }
        require(shotDistance == null || (shotDistance.isFinite() && shotDistance >= 0)) { "Enter a valid shot distance." }
        require(turnoverCause == null || (type in turnovers && turnoverCause in setOf("STEAL", "OUT_OF_BOUNDS", "OTHER", "OFFENSIVE_FOUL")))
    }

    companion object {
        val madeFieldGoals = setOf(EventType.TWO_MADE, EventType.THREE_MADE)
        val turnovers = setOf(EventType.TOV, EventType.OPP_TOV)
        val fieldGoals = madeFieldGoals + setOf(EventType.TWO_MISS, EventType.THREE_MISS,
            EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE, EventType.OPP_TWO_MISS, EventType.OPP_THREE_MISS)
    }
}

fun LiveEvent.toEdit() = EventEdit(id, type, playerId, assistedByPlayerId, period, clockSecRemaining,
    shotX, shotY, shotDistance, turnoverCause, possessionTeam = possessionTeam)

fun isThreePointLocation(x: Float, y: Float): Boolean =
    if (y <= 2.99f) x <= 0.9f || x >= 14.1f else calculateShotDistance(x, y) >= 6.75f
