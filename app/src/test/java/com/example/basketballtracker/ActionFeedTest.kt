package com.example.basketballtracker

import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.*
import org.junit.Assert.*
import org.junit.Test

class ActionFeedTest {
    private fun event(id: Long, type: EventType, group: String? = null, player: Long? = 1,
        assist: Long? = null, status: String = "SYNCED") = LiveEvent(
        id, 1, player, assistedByPlayerId = assist, type = type, period = 1,
        clockSecRemaining = 300, createdAt = id, teamScoreAtEvent = 99,
        opponentScoreAtEvent = 99, actionGroupId = group, syncStatus = status)

    @Test fun linkedActionsShareCardsAndScoresAreComputedBeforeNewestFirstOrdering() {
        val events = listOf(event(1, EventType.TWO_MADE, "shot", assist = 2),
            event(2, EventType.AST, "shot", player = 2),
            event(3, EventType.OPP_THREE_MADE), event(4, EventType.PF, "foul"),
            event(5, EventType.OPP_FT_MADE, "foul"), event(6, EventType.OPP_FT_MISS, "foul"))
        val cards = actionFeedCards(events)
        assertEquals(listOf(4L, 3L, 1L), cards.map { it.first.id })
        assertEquals(listOf(4L, 5L, 6L), cards.first().events.map { it.id })
        assertEquals(2, cards.first().last.teamScoreAtEvent)
        assertEquals(4, cards.first().last.opponentScoreAtEvent)
        assertEquals(2, cards.last().rows.size)
        assertEquals("FOUL", cards.first().title)
        assertEquals("SHOT MADE", cards.last().title)
        assertEquals(99, events.first().teamScoreAtEvent)
        val surviving = actionFeedCards(events.drop(2))
        assertEquals(0, surviving.first().last.teamScoreAtEvent)
    }

    @Test fun linkedPeriodTransitionShowsEachPeriodAtItsOwnClock() {
        val end = event(1, EventType.PERIOD_END, "transition", player = null)
            .copy(clockSecRemaining = 0)
        val start = event(2, EventType.PERIOD_START, "transition", player = null)
            .copy(period = 2, clockSecRemaining = 600)
        val cards = actionFeedCards(listOf(end, start))
        assertEquals(2, cards.size)
        assertEquals("PERIOD STARTED", cards.first().title)
        assertEquals(2, cards.first().first.period)
        assertEquals(600, cards.first().first.clockSecRemaining)
        assertEquals("PERIOD ENDED", cards.last().title)
        assertEquals(1, cards.last().first.period)
        assertEquals(0, cards.last().first.clockSecRemaining)
        assertEquals(end.actionGroupId, start.actionGroupId)
    }

    @Test fun unrelatedEventsAtSameClockStaySeparateAndKeysCannotCollide() {
        val cards = actionFeedCards(listOf(event(1, EventType.TOV), event(2, EventType.STL),
            event(3, EventType.TWO_MISS, "event:1")))
        assertEquals(3, cards.size)
        assertEquals(3, cards.map { it.key }.distinct().size)
        assertEquals(listOf(3L, 2L, 1L), cards.map { it.first.id })
    }

    @Test fun mixedTeamReboundAndPartialSyncRemainInOneCard() {
        val card = actionFeedCards(listOf(event(1, EventType.THREE_MISS, "miss"),
            event(2, EventType.OPP_REB_D, "miss", status = "UPLOADING"))).single()
        assertEquals("SHOT MISSED", card.title)
        assertEquals(listOf("3PA", "DREB"), card.rows.map { actionBadge(it.type) })
        assertEquals(listOf(false, true), card.rows.map { it.type.isOpponentEvent() })
        assertFalse(card.synced)
        assertTrue(card.copy(events = card.events.map { it.copy(syncStatus = "SYNCED") }).synced)
    }

    @Test fun legacyAssistIsShownOnceAndKeepsPlayerIdentity() {
        val legacy = event(1, EventType.TWO_MADE, "shot", assist = 2)
        assertEquals(listOf(1L, 2L), actionFeedCards(listOf(legacy)).single().rows.map { it.playerId })
        val linked = actionFeedCards(listOf(legacy, event(2, EventType.AST, "shot", player = 2))).single()
        assertEquals(1, linked.rows.count { it.type == EventType.AST })
    }

    @Test fun substitutionsMarkersAndAllEventTypesHaveReadableBadges() {
        assertTrue(EventType.entries.all { actionBadge(it).isNotBlank() })
        val substitution = actionFeedCards(listOf(event(1, EventType.SUB_OUT, "sub"),
            event(2, EventType.SUB_IN, "sub", player = 2))).single()
        assertEquals("SUBSTITUTION", substitution.title)
        assertEquals(listOf("OUT", "IN"), substitution.rows.map { actionBadge(it.type) })
        assertEquals("PERIOD STARTED", actionFeedCards(listOf(event(3, EventType.PERIOD_START))).single().title)
    }

    @Test fun blocksPromptReboundsAndShareOneFeedCardWithTheRebound() {
        assertTrue(EventType.BLK.promptsRebound())
        assertTrue(EventType.TWO_MISS.promptsRebound())
        assertTrue(EventType.OPP_THREE_MISS.promptsRebound())
        assertFalse(EventType.TWO_MADE.promptsRebound())
        assertFalse(EventType.FT_MISS.promptsRebound())
        val card = actionFeedCards(listOf(event(1, EventType.BLK, "block"),
            event(2, EventType.REB_DEF, "block", player = 2))).single()
        assertEquals("BLOCK", card.title)
        assertEquals(listOf("BLOCK", "DREB"), card.rows.map { actionBadge(it.type) })
    }


    @Test fun opponentBlockBetweenOurMissAndReboundRetainsTeamColorsAndOneCard() {
        val card = actionFeedCards(listOf(event(1, EventType.TWO_MISS, "blocked"),
            event(2, EventType.OPP_BLK, "blocked", player = null),
            event(3, EventType.REB_OFF, "blocked", player = 2))).single()
        assertEquals("SHOT MISSED", card.title)
        assertEquals(listOf("2PA", "BLOCK", "OREB"), card.rows.map { actionBadge(it.type) })
        assertEquals(listOf(false, true, false), card.rows.map { it.type.isOpponentEvent() })
        assertFalse(EventType.OPP_BLK.requiresPlayer())
    }

}
