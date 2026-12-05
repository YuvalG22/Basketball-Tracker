package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.*
import org.junit.Assert.*
import org.junit.Test

class FullCourtTest {
    @Test fun bothBasketsPreserveCoordinatesClassificationAndDistance() {
        val locations = listOf(7.5f to 1.575f, 0.9f to 2f, 0.91f to 2f,
            14.1f to 2f, 14.09f to 2f, 7.5f to 8.325f, 7.5f to 8.32f,
            3f to 6f, 15f to 14f, 0f to 0f)
        for ((x, y) in locations) {
            val left = courtPosition(x, y, false)
            val right = courtPosition(x, y, true)
            val ours = courtShotAt(left.x, left.y)
            val theirs = courtShotAt(right.x, right.y)
            // Midcourt is deliberately assigned to the opponent.
            if (y == 14f) continue
            assertFalse(ours.opponent)
            assertTrue(theirs.opponent)
            for (shot in listOf(ours, theirs)) {
                assertEquals(x, shot.meta.x, .00001f)
                assertEquals(y, shot.meta.y, .00001f)
            }
            assertEquals(ours.meta.distance, theirs.meta.distance, .00001f)
            assertEquals(ours.eventType(true).name, theirs.eventType(true).name.removePrefix("OPP_"))
            assertEquals(ours.eventType(false).name, theirs.eventType(false).name.removePrefix("OPP_"))
        }
    }

    @Test fun midcourtBelongsToOpponentAndCornerAndArcRulesRemainUnchanged() {
        assertTrue(courtShotAt(14f, 7.5f).opponent)
        assertFalse(courtShotAt(13.999f, 7.5f).opponent)
        assertEquals(EventType.OPP_THREE_MISS, courtShotAt(14f, 7.5f).eventType(false))
        assertTrue(isThreePointShot(.9f, 2f))
        assertFalse(isThreePointShot(.91f, 2f))
        assertTrue(isThreePointShot(14.1f, 2f))
        assertFalse(isThreePointShot(14.09f, 2f))
        assertTrue(isThreePointShot(7.5f, 8.326f))
        assertFalse(isThreePointShot(7.5f, 8.32f))
    }

    @Test fun markersIncludeBothTeamsButExcludeFreeThrowsAndMissingOrInvalidLocations() {
        fun event(type: EventType, x: Float? = 7.5f, y: Float? = 2f) = LiveEvent(
            id = 1, gameId = 1, playerId = null, type = type, period = 1,
            clockSecRemaining = 600, createdAt = 0, teamScoreAtEvent = null,
            opponentScoreAtEvent = null, shotX = x, shotY = y)
        val valid = listOf(event(EventType.TWO_MADE), event(EventType.THREE_MISS),
            event(EventType.OPP_TWO_MISS), event(EventType.OPP_THREE_MADE))
        assertEquals(valid, locatedFieldGoals(valid + listOf(event(EventType.FT_MADE),
            event(EventType.OPP_FT_MISS), event(EventType.TWO_MISS, null),
            event(EventType.OPP_TWO_MISS, Float.NaN), event(EventType.THREE_MADE, 16f))))
    }
}
