package com.example.basketballtracker.features.livegame.domain

import kotlin.math.roundToInt

data class ShootingSplit(val made: Int = 0, val attempts: Int = 0) {
    val percentage: Int? get() = if (attempts == 0) null else (made * 100.0 / attempts).roundToInt()
    operator fun plus(other: ShootingSplit) = ShootingSplit(made + other.made, attempts + other.attempts)
}

data class TeamShootingStats(
    val twoPoint: ShootingSplit,
    val threePoint: ShootingSplit,
    val freeThrows: ShootingSplit,
) {
    val fieldGoals get() = twoPoint + threePoint
}

fun computeTeamShooting(events: List<LiveEvent>, opponent: Boolean = false): TeamShootingStats {
    val counts = events.asSequence()
        .filter { it.syncStatus != "PENDING_DELETE" && it.syncStatus != "DELETED" }
        .groupingBy { it.type }.eachCount()
    fun split(made: EventType, missed: EventType): ShootingSplit {
        val makes = counts[made] ?: 0
        return ShootingSplit(makes, makes + (counts[missed] ?: 0))
    }
    return if (opponent) TeamShootingStats(
        split(EventType.OPP_TWO_MADE, EventType.OPP_TWO_MISS),
        split(EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS),
        split(EventType.OPP_FT_MADE, EventType.OPP_FT_MISS),
    ) else TeamShootingStats(
        split(EventType.TWO_MADE, EventType.TWO_MISS),
        split(EventType.THREE_MADE, EventType.THREE_MISS),
        split(EventType.FT_MADE, EventType.FT_MISS),
    )
}
