package com.example.basketballtracker
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.core.data.mapper.toUploadDto
import org.junit.Assert.*
import org.junit.Test

class SeasonMembershipTest {
    @Test fun newPlayerIsEligibleOnlyForCurrentSeason() {
        val p = PlayerEntity(name = "New", number = 7)
        assertTrue(p.eligibleFor("26/27"))
        assertFalse(p.belongsTo("25/26"))
    }
    @Test fun departureKeepsSeasonMembershipAndPreviousEligibility() {
        val p = PlayerEntity(name = "Returning", number = 7,
            seasonMemberships = "{\"25/26\":\"active\",\"26/27\":\"left\"}")
        assertTrue(p.belongsTo("26/27"))
        assertFalse(p.eligibleFor("26/27"))
        assertTrue(p.eligibleFor("25/26"))
        assertEquals("left", p.toUploadDto().seasonMemberships?.get("26/27"))
        assertFalse(p.copy(isDeleted = true).eligibleFor("25/26"))
    }
    @Test fun migratedPlayersRequireReviewBeforeSelection() {
        val p = PlayerEntity(name = "Review", number = 7, seasonMemberships = "{\"26/27\":\"review-active\"}")
        assertTrue(p.needsSeasonReview())
        assertTrue(p.belongsTo("26/27"))
        assertFalse(p.eligibleFor("26/27"))
        val excluded = p.copy(seasonMemberships = "{\"26/27\":\"excluded\"}")
        assertFalse(excluded.needsSeasonReview())
        assertFalse(excluded.belongsTo("26/27"))
    }
}
