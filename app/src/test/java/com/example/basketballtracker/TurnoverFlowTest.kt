package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.ui.*
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.*
import org.junit.Assert.*
import org.junit.Test

class TurnoverFlowTest {
    private fun pending(opponent: Boolean) = PendingTurnover(opponent, if (opponent) null else 1,
        period = 2, clockSecRemaining = 245, eligibleIds = setOf(1, 2, 3, 4, 5))
    private fun action(opponent: Boolean, cause: TurnoverCause, stealer: Long? = null) =
        buildTurnoverAction(7, pending(opponent), cause, stealer, 1000, 12, 10)

    @Test fun opponentTurnoverCreditsSelectedStealerAndKeepsCapturedTime() {
        val events = action(true, TurnoverCause.STEAL, 3)
        assertEquals(listOf("OPP_TOV", "STL"), events.map { it.type })
        assertNull(events.first().playerId)
        assertEquals(3L, events.last().playerId)
        assertEquals("STEAL", events.first().turnoverCause)
        assertNull(events.last().turnoverCause)
        assertTrue(events.all { it.period == 2 && it.clockSecRemaining == 245 && it.gameId == 7L })
        assertEquals(2, events.map { it.syncKey }.distinct().size)
        assertTrue(events.all { it.teamScoreAtEvent == 12 && it.opponentScoreAtEvent == 10 })
    }

    @Test fun ourTurnoverCreditsOpponentStealAtTeamLevel() {
        val events = action(false, TurnoverCause.STEAL)
        assertEquals(listOf("TOV", "OPP_STL"), events.map { it.type })
        assertEquals(1L, events.first().playerId)
        assertNull(events.last().playerId)
        assertTrue(EventType.valueOf(events.last().type).isOpponentEvent())
    }

    @Test fun otherAndOutOfBoundsSaveOneTurnoverAndNoStealForBothTeams() {
        for (opponent in listOf(false, true)) for (cause in listOf(TurnoverCause.OTHER, TurnoverCause.OUT_OF_BOUNDS)) {
            val event = action(opponent, cause).single()
            assertEquals(if (opponent) "OPP_TOV" else "TOV", event.type)
            assertEquals(cause.name, event.turnoverCause)
        }
    }

    @Test fun missingOrBenchStealersCannotBeCredited() {
        for (stealer in listOf(null, 6L)) {
            assertThrows(IllegalArgumentException::class.java) { action(true, TurnoverCause.STEAL, stealer) }
        }
        assertThrows(IllegalArgumentException::class.java) { action(false, TurnoverCause.STEAL, 3) }
        assertThrows(IllegalArgumentException::class.java) { action(true, TurnoverCause.OTHER, 3) }
    }

    @Test fun linkedTurnoverAndStealShareCardAndOnlyOurPlayerGetsTheSteal() {
        val raw = action(true, TurnoverCause.STEAL, 3)
        val events = raw.mapIndexed { index, e -> LiveEvent((index + 1).toLong(), 7, e.playerId,
            type = EventType.valueOf(e.type), period = e.period, clockSecRemaining = e.clockSecRemaining,
            createdAt = e.createdAt, teamScoreAtEvent = e.teamScoreAtEvent,
            opponentScoreAtEvent = e.opponentScoreAtEvent, actionGroupId = "turnover", turnoverCause = e.turnoverCause) }
        val card = actionFeedCards(events).single()
        assertEquals("TURNOVER", card.title)
        assertEquals(listOf("TO", "STEAL"), card.rows.map { actionBadge(it.type) })
        assertEquals(listOf(true, false), card.rows.map { it.type.isOpponentEvent() })
        val box = computeBoxByPlayer(events, 600, 2, 245)
        assertEquals(1, box[3L]?.stl)
        assertEquals(0, computeTeamScore(events))
        assertEquals(0, computeOppScore(events))
    }
}
