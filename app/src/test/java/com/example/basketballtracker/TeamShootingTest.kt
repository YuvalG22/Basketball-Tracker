package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import org.junit.Assert.*
import org.junit.Test

class TeamShootingTest {
    private fun event(id: Int, type: EventType) = LiveEvent(id = id.toLong(), gameId = 1,
        playerId = null, type = type, period = 1, clockSecRemaining = 500,
        createdAt = id.toLong(), teamScoreAtEvent = null, opponentScoreAtEvent = null)

    @Test fun bothTeamsCountAllRecordedShotsAndFieldGoalsExcludeFreeThrows() {
        val events = listOf(EventType.TWO_MADE, EventType.TWO_MISS, EventType.THREE_MISS,
            EventType.FT_MADE, EventType.FT_MADE, EventType.OPP_TWO_MISS,
            EventType.OPP_THREE_MADE, EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS,
            EventType.OPP_FT_MISS, EventType.OPP_PF, EventType.AST).mapIndexed(::event)
        val team = computeTeamShooting(events)
        assertEquals(ShootingSplit(1, 2), team.twoPoint)
        assertEquals(ShootingSplit(0, 1), team.threePoint)
        assertEquals(ShootingSplit(2, 2), team.freeThrows)
        assertEquals(ShootingSplit(1, 3), team.fieldGoals)
        assertEquals(33, team.fieldGoals.percentage)
        val opponent = computeTeamShooting(events, true)
        assertEquals(ShootingSplit(0, 1), opponent.twoPoint)
        assertEquals(ShootingSplit(2, 3), opponent.threePoint)
        assertEquals(ShootingSplit(0, 1), opponent.freeThrows)
        assertEquals(ShootingSplit(2, 4), opponent.fieldGoals)
        assertEquals(67, opponent.threePoint.percentage)
    }

    @Test fun undoDeletionAndCorrectionsRecomputeFromSurvivingEvents() {
        val made = event(1, EventType.FT_MADE)
        val miss = event(2, EventType.FT_MISS)
        assertEquals(ShootingSplit(1, 2), computeTeamShooting(listOf(made, miss)).freeThrows)
        for (status in listOf("PENDING_DELETE", "DELETED")) {
            assertEquals(ShootingSplit(0, 1), computeTeamShooting(listOf(made.copy(syncStatus = status), miss)).freeThrows)
        }
        assertEquals(ShootingSplit(0, 2), computeTeamShooting(listOf(made.copy(type = EventType.FT_MISS), miss)).freeThrows)
        assertEquals(ShootingSplit(1, 1), computeTeamShooting(listOf(made)).freeThrows)
    }

    @Test fun noAttemptsHaveNoPercentageAndRecordedMissesHaveZeroPercent() {
        assertNull(computeTeamShooting(emptyList()).fieldGoals.percentage)
        assertNull(computeTeamShooting(emptyList(), true).freeThrows.percentage)
        assertEquals(0, computeTeamShooting(listOf(event(1, EventType.TWO_MISS))).twoPoint.percentage)
        assertEquals(100, computeTeamShooting(listOf(event(1, EventType.THREE_MADE))).threePoint.percentage)
    }
}
