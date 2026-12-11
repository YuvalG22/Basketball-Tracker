package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import org.junit.Assert.*
import org.junit.Test

class PossessionTest {
    private fun e(id: Long, type: EventType, period: Int = 1, team: String? = null,
                  number: Int? = null, total: Int? = null) = LiveEvent(
        id = id, gameId = 1, playerId = null, type = type, period = period,
        clockSecRemaining = 600 - id.toInt(), createdAt = id,
        teamScoreAtEvent = null, opponentScoreAtEvent = null, possessionTeam = team,
        freeThrowNumber = number, freeThrowTotal = total)
    private val jump get() = e(1, EventType.JUMP_BALL, team = "team")

    @Test fun openingWinnerDeterminesAllFourQuarterStarts() {
        for (winner in listOf("team", "opponent")) {
            val events = listOf(jump.copy(possessionTeam = winner), e(2, EventType.TOV))
            assertEquals(otherTeam(winner), computePossession(listOf(jump.copy(possessionTeam = winner)), 2))
            assertEquals(otherTeam(winner), computePossession(events, 3))
            assertEquals(winner, computePossession(events, 4))
        }
    }

    @Test fun missesBlocksFoulsAndSubstitutionsPreserveAttackingTurn() {
        val events = listOf(jump, e(2, EventType.TWO_MISS), e(3, EventType.OPP_BLK),
            e(4, EventType.OPP_PF), e(5, EventType.SUB_IN))
        assertEquals("team", computePossession(events, 1))
        assertEquals("opponent", computePossession(events + e(6, EventType.OPP_REB_D), 1))
        assertEquals("team", computePossession(events + e(6, EventType.REB_OFF), 1))
    }

    @Test fun linkedTurnoverAndStealAssignOneNewOwner() {
        val events = listOf(jump, e(2, EventType.TOV), e(3, EventType.OPP_STL))
        assertEquals("opponent", computePossession(events, 1))
        assertEquals("team", computePossession(events + e(4, EventType.OPP_THREE_MADE), 1))
    }

    @Test fun onlyFinalMadeFreeThrowChangesOwner() {
        val first = e(2, EventType.FT_MADE, number = 1, total = 2)
        assertEquals("team", computePossession(listOf(jump, first), 1))
        assertEquals("opponent", computePossession(listOf(jump, first,
            e(3, EventType.FT_MADE, number = 2, total = 2)), 1))
        val miss = e(3, EventType.FT_MISS, number = 2, total = 2)
        assertEquals("team", computePossession(listOf(jump, first, miss), 1))
        assertEquals("opponent", computePossession(listOf(jump, first, miss, e(4, EventType.OPP_REB_D)), 1))
        assertEquals("team", computePossession(listOf(jump, e(2, EventType.FT_MADE)), 1))
    }

    @Test fun awardsManualCorrectionsDeletionAndOvertimeReplay() {
        val award = e(3, EventType.POSSESSION_AWARD, team = "opponent")
        assertEquals("opponent", computePossession(listOf(jump, award), 1))
        assertEquals("team", computePossession(listOf(jump, award.copy(syncStatus = "PENDING_DELETE")), 1))
        assertEquals("team", computePossession(listOf(jump, award.copy(possessionTeam = "team")), 1))
        assertNull(computePossession(listOf(jump), 5))
        val ot = e(4, EventType.JUMP_BALL, period = 5, team = "opponent")
        assertEquals("opponent", computePossession(listOf(jump, ot), 5))
        assertNull(computePossession(listOf(jump, ot), 6))
        assertNull(computePossession(emptyList(), 1))
    }
}
