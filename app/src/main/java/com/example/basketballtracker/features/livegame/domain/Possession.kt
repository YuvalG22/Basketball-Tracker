package com.example.basketballtracker.features.livegame.domain

fun otherTeam(team: String): String = if (team == "team") "opponent" else "team"

/** The recorder's attacking turn, including shots awaiting their outcome. */
fun computePossession(events: List<LiveEvent>, currentPeriod: Int): String? {
    val ordered = events.filter { it.syncStatus !in setOf("PENDING_DELETE", "DELETED") }
        .sortedWith(compareBy({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder }, { it.orderKey }))
    val openingWinner = ordered.firstOrNull { it.period == 1 && it.type == EventType.JUMP_BALL }?.possessionTeam
    var possession: String? = when (currentPeriod) {
        1, 4 -> openingWinner
        2, 3 -> openingWinner?.let(::otherTeam)
        else -> null
    }
    for (event in ordered.filter { it.period == currentPeriod }) {
        val side = if (event.type.isOpponentEvent()) "opponent" else "team"
        when (event.type) {
            EventType.JUMP_BALL, EventType.POSSESSION_AWARD -> possession = event.possessionTeam
            EventType.REB_OFF, EventType.REB_DEF, EventType.OPP_REB_O, EventType.OPP_REB_D,
            EventType.STL, EventType.OPP_STL -> possession = side
            EventType.TOV, EventType.OPP_TOV, EventType.TWO_MADE, EventType.THREE_MADE,
            EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE -> possession = otherTeam(side)
            EventType.FT_MADE, EventType.OPP_FT_MADE ->
                if (event.freeThrowNumber != null && event.freeThrowNumber == event.freeThrowTotal)
                    possession = otherTeam(side)
            else -> Unit
        }
    }
    return possession
}
