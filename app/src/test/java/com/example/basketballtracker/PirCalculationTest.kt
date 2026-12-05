package com.example.basketballtracker

import com.example.basketballtracker.core.data.db.entities.EventEntity
import com.example.basketballtracker.core.data.db.entities.GameEntity
import com.example.basketballtracker.core.data.db.entities.GameStatus
import com.example.basketballtracker.features.livegame.data.toDomain
import com.example.basketballtracker.features.livegame.domain.computeBoxByPlayer
import com.example.basketballtracker.features.livegame.domain.shotsRejectedByPlayer
import com.example.basketballtracker.features.players.data.buildPlayerGameStats
import com.example.basketballtracker.features.stats.data.SeasonalData
import org.junit.Assert.assertEquals
import org.junit.Test

class PirCalculationTest {
    private val game = GameEntity(id = 10, opponentName = "Visitors", roundNumber = 1,
        gameDateEpoch = 0, createdAt = 0, quarterLengthSec = 600, quartersCount = 4,
        status = GameStatus.FINISHED, season = "26/27")

    private fun event(type: String, player: Long? = 1, group: String? = null, period: Int = 1) =
        EventEntity(gameId = game.id, playerId = player, type = type, period = period,
            clockSecRemaining = 300, createdAt = 0, actionGroupId = group)

    private fun sample() = listOf(
        event("THREE_MADE"), event("TWO_MADE"), event("FT_MADE"),
        event("REB_OFF"), event("REB_DEF"), event("AST"), event("STL"), event("BLK"), event("PF_DRAWN"),
        event("TWO_MISS", group = "blocked"), event("OPP_BLK", null, "blocked"),
        event("THREE_MISS", period = 2), event("FT_MISS"), event("TOV"), event("PF"), event("TECH_PLAYER"),
        event("TECH_BENCH", null), event("TECH_COACH", null), event("OPP_THREE_MADE", null)
    )

    @Test fun fullFormulaAgreesAcrossLiveGamePlayerAndSeasonStats() {
        val events = sample()
        // 6 points + 2 rebounds + assist + steal + block + foul drawn = 12.
        // Two FG misses + FT miss + turnover + shot rejected + two player fouls = 7.
        val live = computeBoxByPlayer(events.map { it.toDomain() }, 600, 4, 0).getValue(1)
        val player = buildPlayerGameStats(1, game, events)
        val season = SeasonalData(games = listOf(game), events = events).stats("26/27").single()
        assertEquals(5, live.pir)
        assertEquals(5, player.pir)
        assertEquals(5, season.pir)
        assertEquals(1, live.shotsRejected)
        assertEquals(1, player.shotsRejected)
        assertEquals(1, season.shotsRejected)
    }

    @Test fun quarterDrilldownRetainsTheUnassignedBlockAndNegativePir() {
        val all = buildPlayerGameStats(1, game, sample())
        val first = buildPlayerGameStats(1, game, all.gameEvents, selectedPeriod = 1)
        val second = buildPlayerGameStats(1, game, all.gameEvents, selectedPeriod = 2)
        assertEquals(6, first.pir)
        assertEquals(1, first.shotsRejected)
        assertEquals(-1, second.pir)
        assertEquals(0, second.shotsRejected)
        assertEquals(all.pir, first.pir + second.pir)
        assertEquals(0, buildPlayerGameStats(2, game, sample()).pir)
    }

    @Test fun deletedBlocksUndoAndDuplicatesDoNotCorruptAttribution() {
        val miss = event("TWO_MISS", group = "block")
        val block = event("OPP_BLK", null, "block")
        fun stats(events: List<EventEntity>) = buildPlayerGameStats(1, game, events)
        assertEquals(-2, stats(listOf(miss, block, block.copy(id = 2))).pir)
        for (status in listOf("PENDING_DELETE", "DELETED")) {
            assertEquals(-1, stats(listOf(miss, block.copy(syncStatus = status))).pir)
            assertEquals(0, stats(listOf(miss.copy(syncStatus = status), block)).pir)
        }
        assertEquals(-1, stats(listOf(miss)).pir)
        assertEquals(0, stats(emptyList()).pir)
    }

    @Test fun attributionDoesNotGuessForUnlinkedAmbiguousOrOtherGameBlocks() {
        val miss = event("TWO_MISS", group = "shared")
        val block = event("OPP_BLK", null, "shared")
        fun counts(events: List<EventEntity>) = shotsRejectedByPlayer(events.map { it.toDomain() })
        assertEquals(emptyMap<Long, Int>(), counts(listOf(miss, block.copy(gameId = 99))))
        assertEquals(emptyMap<Long, Int>(), counts(listOf(miss, block.copy(period = 2))))
        assertEquals(emptyMap<Long, Int>(), counts(listOf(miss.copy(actionGroupId = null), block)))
        assertEquals(emptyMap<Long, Int>(), counts(listOf(miss, event("THREE_MISS", 2, "shared"), block)))
        assertEquals(emptyMap<Long, Int>(), counts(listOf(miss, event("BLK", 2, "shared"))))
        assertEquals(emptyMap<Long, Int>(), counts(listOf(event("OPP_TWO_MISS", null, "shared"), block)))
        val bothGames = listOf(miss, block, miss.copy(gameId = 11), block.copy(gameId = 11))
        assertEquals(mapOf(1L to 2), counts(bothGames))
        val season = SeasonalData(games = listOf(game, game.copy(id = 11)), events = bothGames)
            .stats("26/27").single()
        assertEquals(-4, season.pir)
        assertEquals(2, season.gp)
    }
}
