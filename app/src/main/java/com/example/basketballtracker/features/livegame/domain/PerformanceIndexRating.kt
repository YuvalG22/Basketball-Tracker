package com.example.basketballtracker.features.livegame.domain

fun calculatePir(
    points: Int, rebounds: Int, assists: Int, steals: Int, blocks: Int, foulsDrawn: Int,
    missedFieldGoals: Int, missedFreeThrows: Int, turnovers: Int, shotsRejected: Int, fouls: Int
): Int = points + rebounds + assists + steals + blocks + foulsDrawn -
    missedFieldGoals - missedFreeThrows - turnovers - shotsRejected - fouls

/** An opponent block belongs to our shooter only when one surviving miss identifies them. */
fun shotsRejectedByPlayer(events: List<LiveEvent>): Map<Long, Int> {
    val counts = mutableMapOf<Long, Int>()
    events.asSequence()
        .filter { it.syncStatus !in setOf("PENDING_DELETE", "DELETED") && !it.actionGroupId.isNullOrBlank() }
        .groupBy { Triple(it.gameId, it.actionGroupId, it.period) }
        .values.forEach { action ->
            if (action.none { it.type == EventType.OPP_BLK }) return@forEach
            val miss = action.filter { it.type == EventType.TWO_MISS || it.type == EventType.THREE_MISS }
                .singleOrNull() ?: return@forEach
            val player = miss.playerId ?: return@forEach
            counts[player] = (counts[player] ?: 0) + 1
        }
    return counts
}
