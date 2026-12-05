package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.utils.calculateShotDistance
import org.junit.Assert.*
import org.junit.Test

class EventEditTest {
    private fun edit(type: EventType) = EventEdit(1, type, if (type.isOpponentEvent()) null else 1,
        null, 1, 300, null, null, null, null)

    @Test fun movingShotsChangesOnlyTheirPointValueAndDerivedLocationData() {
        for (type in EventEdit.fieldGoals) {
            val original = edit(type)
            val made = type.name.endsWith("MADE")
            for ((x, y, points) in listOf(Triple(7.5f, 2f, "TWO"), Triple(.5f, 2f, "THREE"), Triple(7.5f, 10f, "THREE"))) {
                val moved = original.withShotLocation(x, y)
                val expected = "${if (type.isOpponentEvent()) "OPP_" else ""}${points}_${if (made) "MADE" else "MISS"}"
                assertEquals(expected, moved.type.name)
                assertEquals(original.playerId, moved.playerId)
                assertEquals(original.period, moved.period)
                assertEquals(original.clockSecRemaining, moved.clockSecRemaining)
                assertEquals(calculateShotDistance(x, y), moved.shotDistance!!, .00001f)
                moved.validate(600)
                moved.validateChangesFrom(original)
            }
        }
    }

    @Test fun eventTypesCannotBeChangedDirectlyOrByChangingShotOutcomeOrTeam() {
        for (type in listOf(EventType.REB_DEF, EventType.BLK, EventType.FT_MADE, EventType.TWO_MADE)) {
            val original = edit(type)
            try { original.copy(type = EventType.STL).validateChangesFrom(original); fail("Direct type change accepted") }
            catch (_: IllegalArgumentException) { }
        }
        val shot = edit(EventType.TWO_MADE)
        for (type in listOf(EventType.THREE_MISS, EventType.OPP_THREE_MADE, EventType.TWO_MADE)) {
            try { shot.withShotLocation(.5f, 2f).copy(type = type).validateChangesFrom(shot); fail("Invalid shot change accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun blockAndReboundEditsKeepTheirTypesAndOnlyReassignPlayers() {
        for (type in listOf(EventType.BLK, EventType.REB_OFF, EventType.REB_DEF)) {
            val original = edit(type)
            val reassigned = original.copy(playerId = 2)
            reassigned.validate(600)
            reassigned.validateChangesFrom(original)
            assertEquals(type, reassigned.type)
            try { original.withShotLocation(7.5f, 2f); fail("Non-shot has a court location") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun courtBoundariesUseTheRecordingRulesAndRejectInvalidLocations() {
        assertTrue(isThreePointLocation(.9f, 2f))
        assertFalse(isThreePointLocation(.91f, 2f))
        assertTrue(isThreePointLocation(14.1f, 2f))
        assertFalse(isThreePointLocation(14.09f, 2f))
        assertTrue(isThreePointLocation(7.5f, 8.326f))
        assertFalse(isThreePointLocation(7.5f, 8.32f))
        for ((x, y) in listOf(-1f to 2f, 16f to 2f, 7f to 15f, Float.NaN to 2f)) {
            try { edit(EventType.TWO_MADE).withShotLocation(x, y); fail("Invalid location accepted") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
