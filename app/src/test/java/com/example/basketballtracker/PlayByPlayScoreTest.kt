package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import org.junit.Assert.*
import org.junit.Test

class PlayByPlayScoreTest {
    @Test fun deletedEarlierBasketDoesNotLeaveStaleLaterScores() {
        fun event(id: Long, type: EventType) = LiveEvent(id, 1, null, type = type,
            period = 1, clockSecRemaining = 500, createdAt = id,
            teamScoreAtEvent = 99, opponentScoreAtEvent = 99)
        val original = listOf(event(1, EventType.TWO_MADE), event(2, EventType.OPP_THREE_MADE),
            event(3, EventType.FT_MADE), event(4, EventType.OPP_PF))
        val corrected = original.drop(1).withRunningScores()
        assertEquals(listOf(0, 1, 1), corrected.map { it.teamScoreAtEvent })
        assertEquals(listOf(3, 3, 3), corrected.map { it.opponentScoreAtEvent })
        assertTrue(original.all { it.teamScoreAtEvent == 99 })
    }
}
