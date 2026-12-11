package com.example.basketballtracker.features.livegame.ui.panels

import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.LiveEvent
import com.example.basketballtracker.features.livegame.domain.formatEventPBP
import com.example.basketballtracker.features.livegame.domain.withRunningScores

internal data class ActionFeedRow(val type: EventType, val playerId: Long?, val possessionTeam: String? = null)

internal data class ActionFeedCard(val key: String, val events: List<LiveEvent>) {
    val first get() = events.first()
    val last get() = events.last()
    val synced get() = events.all { it.syncStatus == "SYNCED" }
    val title get() = when (first.type) {
        EventType.TWO_MADE, EventType.THREE_MADE, EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE -> "SHOT MADE"
        EventType.TWO_MISS, EventType.THREE_MISS, EventType.OPP_TWO_MISS, EventType.OPP_THREE_MISS -> "SHOT MISSED"
        EventType.FT_MADE, EventType.OPP_FT_MADE -> "FREE THROW MADE"
        EventType.FT_MISS, EventType.OPP_FT_MISS -> "FREE THROW MISSED"
        EventType.TOV, EventType.OPP_TOV -> "TURNOVER"
        EventType.BLK, EventType.OPP_BLK -> "BLOCK"
        EventType.PF, EventType.OPP_PF -> if (events.any { it.foulKind == "OFFENSIVE" }) "OFFENSIVE FOUL" else "FOUL"
        EventType.TECH_PLAYER, EventType.TECH_BENCH, EventType.TECH_COACH,
        EventType.OPP_TECH_PLAYER, EventType.OPP_TECH_BENCH, EventType.OPP_TECH_COACH -> "TECHNICAL FOUL"
        EventType.SUB_IN, EventType.SUB_OUT -> "SUBSTITUTION"
        EventType.PERIOD_START -> "PERIOD STARTED"
        EventType.PERIOD_END -> "PERIOD ENDED"
        else -> formatEventPBP(first.type).uppercase(java.util.Locale.ROOT)
    }
    val rows get() = buildList {
        events.forEach { event ->
            add(ActionFeedRow(event.type, event.playerId, event.possessionTeam))
            val assist = event.assistedByPlayerId
            if (assist != null && event.type in setOf(EventType.TWO_MADE, EventType.THREE_MADE) &&
                events.none { it.type == EventType.AST && it.playerId == assist }) {
                add(ActionFeedRow(EventType.AST, assist))
            }
        }
    }
}

/** Input follows the surviving chronological timeline; score it before reversing presentation. */
internal fun actionFeedCards(events: List<LiveEvent>): List<ActionFeedCard> = events.withRunningScores()
    .groupBy { event ->
        // A period transition is saved atomically, but each period needs its own timestamp.
        event.actionGroupId?.let { "group:${event.gameId}:${event.period}:$it" } ?: "event:${event.id}"
    }
    .map { (key, members) -> ActionFeedCard(key, members) }
    .asReversed()

internal fun actionBadge(type: EventType): String = when (type) {
    EventType.TWO_MADE, EventType.OPP_TWO_MADE -> "2PM"
    EventType.TWO_MISS, EventType.OPP_TWO_MISS -> "2PA"
    EventType.THREE_MADE, EventType.OPP_THREE_MADE -> "3PM"
    EventType.THREE_MISS, EventType.OPP_THREE_MISS -> "3PA"
    EventType.FT_MADE, EventType.OPP_FT_MADE -> "FTM"
    EventType.FT_MISS, EventType.OPP_FT_MISS -> "FTA"
    EventType.REB_OFF, EventType.OPP_REB_O -> "OREB"
    EventType.REB_DEF, EventType.OPP_REB_D -> "DREB"
    EventType.AST, EventType.OPP_AST -> "AST"
    EventType.STL, EventType.OPP_STL -> "STEAL"
    EventType.TOV, EventType.OPP_TOV -> "TO"
    EventType.BLK, EventType.OPP_BLK -> "BLOCK"
    EventType.PF, EventType.OPP_PF -> "PF"
    EventType.PF_DRAWN -> "FD"
    EventType.TECH_PLAYER, EventType.OPP_TECH_PLAYER -> "TECH-P"
    EventType.TECH_BENCH, EventType.OPP_TECH_BENCH -> "TECH-B"
    EventType.TECH_COACH, EventType.OPP_TECH_COACH -> "TECH-C"
    EventType.SUB_IN -> "IN"
    EventType.SUB_OUT -> "OUT"
    EventType.JUMP_BALL -> "JUMP"
    EventType.POSSESSION_AWARD -> "BALL"
    EventType.PERIOD_START -> "START"
    EventType.PERIOD_END -> "END"
}
