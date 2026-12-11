package com.example.basketballtracker.features.livegame.domain

import com.example.basketballtracker.core.data.db.entities.EventEntity
import kotlin.collections.iterator
import kotlin.math.max

import kotlin.math.roundToInt

enum class EventType {
    FT_MADE, FT_MISS,
    TWO_MADE, TWO_MISS,
    THREE_MADE, THREE_MISS,
    REB_OFF, REB_DEF,
    AST, STL, TOV, BLK, PF, PF_DRAWN,
    TECH_PLAYER, TECH_BENCH, TECH_COACH,
    OPP_TECH_PLAYER, OPP_TECH_BENCH, OPP_TECH_COACH,
    SUB_IN, SUB_OUT,

    //opponent events
    OPP_TWO_MADE,
    OPP_THREE_MADE,
    OPP_FT_MISS,
    OPP_TWO_MISS,
    OPP_THREE_MISS,
    OPP_FT_MADE,
    OPP_PF,
    OPP_REB_O,
    OPP_REB_D,
    OPP_BLK,
    OPP_TOV, OPP_STL, OPP_AST,

    JUMP_BALL, POSSESSION_AWARD,
    PERIOD_START,
    PERIOD_END;

    fun isOpponentEvent(): Boolean = when (this) {
        OPP_TWO_MADE,
        OPP_THREE_MADE,
        OPP_FT_MADE,
        OPP_FT_MISS,
        OPP_TWO_MISS,
        OPP_THREE_MISS,
        OPP_TECH_PLAYER, OPP_TECH_BENCH, OPP_TECH_COACH,
        OPP_PF,
        OPP_REB_O,
        OPP_REB_D, OPP_BLK, OPP_TOV, OPP_STL, OPP_AST -> true

        else -> false
    }

    fun isPersonalFoul(): Boolean = this == PF || this == TECH_PLAYER

    fun isScoreEvent(): Boolean = when (this) {
        TWO_MADE, THREE_MADE, FT_MADE, OPP_TWO_MADE, OPP_THREE_MADE, OPP_FT_MADE, PERIOD_START, PERIOD_END -> true
        else -> false
    }

    fun isShotEvent(): Boolean = when (this) {
        TWO_MADE, TWO_MISS, THREE_MADE, THREE_MISS -> true
        else -> false
    }

    fun promptsRebound(): Boolean = when (this) {
        TWO_MISS, THREE_MISS, OPP_TWO_MISS, OPP_THREE_MISS, BLK, OPP_BLK -> true
        else -> false
    }

    fun requiresPlayer(): Boolean = when (this) {
        TWO_MADE,
        TWO_MISS,
        THREE_MADE,
        THREE_MISS,
        FT_MADE,
        FT_MISS,
        REB_DEF,
        REB_OFF,
        AST,
        STL,
        BLK,
        TOV,
        PF_DRAWN,
        PF -> true

        else -> false // Opponent / System
    }
}

data class GameClock(
    val period: Int = 1,
    val secRemaining: Int,
    val isRunning: Boolean = false
)

data class ShotMeta(
    val x: Float,
    val y: Float,
    val distance: Float
)

enum class ShotZone {
    RESTRICTED_AREA,
    PAINT,

    LEFT_SHORT_MID,
    RIGHT_SHORT_MID,

    LEFT_CORNER_MID,
    RIGHT_CORNER_MID,
    LEFT_WING_MID,
    RIGHT_WING_MID,
    TOP_MID,

    LEFT_CORNER_3,
    RIGHT_CORNER_3,
    LEFT_WING_3,
    RIGHT_WING_3,
    TOP_3
}

data class LiveEvent(
    val id: Long,
    val gameId: Long,
    val playerId: Long?,
    val assistedByPlayerId: Long? = null,
    val type: EventType,
    val period: Int,
    val clockSecRemaining: Int,
    val createdAt: Long,
    val teamScoreAtEvent: Int?,
    val opponentScoreAtEvent: Int?,
    val shotX: Float? = null,
    val shotY: Float? = null,
    val shotDistance: Float? = null,
    val actionGroupId: String? = null,
    val shotZone: String? = null,
    val sourceOrder: Long = id,
    val orderKey: String = id.toString().padStart(20, '0'),
    val syncStatus: String = "PENDING",
    val turnoverCause: String? = null,
    val possessionTeam: String? = null,
    val freeThrowNumber: Int? = null,
    val freeThrowTotal: Int? = null,
    val foulKind: String? = null,
)

/** Presentation scores follow the surviving timeline, without rewriting cloud event snapshots. */
fun List<LiveEvent>.withRunningScores(): List<LiveEvent> {
    var team = 0
    var opponent = 0
    return map { event ->
        when (event.type) {
            EventType.TWO_MADE -> team += 2
            EventType.THREE_MADE -> team += 3
            EventType.FT_MADE -> team++
            EventType.OPP_TWO_MADE -> opponent += 2
            EventType.OPP_THREE_MADE -> opponent += 3
            EventType.OPP_FT_MADE -> opponent++
            else -> Unit
        }
        event.copy(teamScoreAtEvent = team, opponentScoreAtEvent = opponent)
    }
}

data class PlayerBox(
    val playerId: Long,
    var secondsPlayed: Int = 0,
    var plusMinus: Int = 0,
    var pts: Int = 0,
    var twom: Int = 0, var twoa: Int = 0,
    var threem: Int = 0, var threea: Int = 0,
    var ftm: Int = 0, var fta: Int = 0,
    var rebOff: Int = 0,
    var rebDef: Int = 0,
    var ast: Int = 0,
    var tov: Int = 0,
    var stl: Int = 0,
    var blk: Int = 0,
    var pf: Int = 0,
    var foulsDrawn: Int = 0,
    var shotsRejected: Int = 0,
) {
    val pir get() = calculatePir(pts, rebTotal, ast, stl, blk, foulsDrawn,
        fga - fgm, fta - ftm, tov, shotsRejected, pf)

    val fgm get() = twom + threem
    val fga get() = twoa + threea
    val rebTotal get() = rebOff + rebDef

    val ftPct get() = pct(ftm, fta)
    val fgPct get() = pct(fgm, fga)
    val threePct get() = pct(threem, threea)

    private fun pct(made: Int, att: Int): Int {
        if (att == 0) return 0
        return ((made * 100.0) / att).roundToInt()
    }
}

fun String?.toShotZoneOrNull(): ShotZone? {
    return try {
        if (this == null) null
        else ShotZone.valueOf(this)
    } catch (e: Exception) {
        null
    }
}

data class ZoneStats(
    val zone: ShotZone,
    val made: Int,
    val attempted: Int
) {
    val percentage: Float
        get() = if (attempted == 0) 0f
        else made.toFloat() / attempted
}

fun computeBoxByPlayer(
    events: List<LiveEvent>,
    quarterLengthSec: Int,
    currentPeriod: Int,
    currentClockSecRemaining: Int,
    secondsPlayedById: Map<Long, Int>? = null,
    plusMinusById: Map<Long, Int>? = null,
): Map<Long, PlayerBox> {

    val minutesMap = secondsPlayedById ?: computeSecondsPlayedByPlayer(
        events,
        quarterLengthSec,
        currentPeriod,
        currentClockSecRemaining
    )
    val plusMinusMap = plusMinusById ?: computePlusMinusByPlayer(events)

    val boxMap = mutableMapOf<Long, PlayerBox>()

    for (e in events.filter { it.syncStatus !in setOf("PENDING_DELETE", "DELETED") }) {
        val pid = e.playerId ?: continue

        val box = boxMap.getOrPut(pid) {
            PlayerBox(
                playerId = pid,
                plusMinus = plusMinusMap[pid] ?: 0,
                secondsPlayed = minutesMap[pid] ?: 0
            )
        }

        when (e.type) {
            EventType.FT_MADE -> {
                box.ftm++; box.fta++; box.pts += 1
            }

            EventType.FT_MISS -> box.fta++

            EventType.TWO_MADE -> {
                box.twom++; box.twoa++; box.pts += 2
            }

            EventType.TWO_MISS -> box.twoa++

            EventType.THREE_MADE -> {
                box.threem++; box.threea++; box.pts += 3
            }

            EventType.THREE_MISS -> box.threea++

            EventType.REB_OFF -> box.rebOff++
            EventType.REB_DEF -> box.rebDef++
            EventType.AST -> box.ast++
            EventType.TOV -> box.tov++
            EventType.STL -> box.stl++
            EventType.BLK -> box.blk++
            EventType.PF, EventType.TECH_PLAYER -> box.pf++
            EventType.PF_DRAWN -> box.foulsDrawn++

            else -> Unit
        }
    }
    shotsRejectedByPlayer(events).forEach { (id, count) ->
        boxMap.getOrPut(id) { PlayerBox(playerId = id) }.shotsRejected = count
    }
    return boxMap
}

fun computeTeamScore(events: List<LiveEvent>): Int {
    fun c(t: EventType) = events.count { it.type == t }

    val ftm = c(EventType.FT_MADE)
    val twom = c(EventType.TWO_MADE)
    val threem = c(EventType.THREE_MADE)

    val pts = ftm * 1 + twom * 2 + threem * 3

    return pts
}

fun computeOppScore(events: List<LiveEvent>): Int {
    fun c(t: EventType) = events.count { it.type == t }

    val ftm = c(EventType.OPP_FT_MADE)
    val twom = c(EventType.OPP_TWO_MADE)
    val threem = c(EventType.OPP_THREE_MADE)

    val pts = ftm * 1 + twom * 2 + threem * 3

    return pts
}

fun computeOnCourtIds(events: List<LiveEvent>): Set<Long> {
    val onCourt = linkedSetOf<Long>()
    for (e in events.sortedWith(compareBy<LiveEvent>({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder }, { it.orderKey }))) {
        val pid = e.playerId ?: continue
        when (e.type) {
            EventType.SUB_IN -> onCourt.add(pid)
            EventType.SUB_OUT -> onCourt.remove(pid)
            else -> Unit
        }
    }
    return onCourt
}

fun computeSecondsPlayedByPlayer(
    events: List<LiveEvent>,
    quarterLengthSec: Int,
    currentPeriod: Int,
    currentClockSecRemaining: Int
): Map<Long, Int> {
    val nowT = toGameElapsedSec(
        period = currentPeriod,
        clockSecRemaining = currentClockSecRemaining,
        quarterLengthSec = quarterLengthSec
    )

    val sorted = events.sortedWith(
        compareBy<LiveEvent>({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder }, { it.orderKey })
    )

    val inTime = mutableMapOf<Long, Int>()
    val total = mutableMapOf<Long, Int>()

    for (e in sorted) {
        val pid = e.playerId ?: continue
        if (e.type != EventType.SUB_IN && e.type != EventType.SUB_OUT) continue

        val t = toGameElapsedSec(e.period, e.clockSecRemaining, quarterLengthSec)
        if (t > nowT) continue

        when (e.type) {
            EventType.SUB_IN -> {
                if (!inTime.containsKey(pid)) inTime[pid] = t
            }

            EventType.SUB_OUT -> {
                val tIn = inTime.remove(pid) ?: continue
                val delta = max(0, t - tIn)
                total[pid] = (total[pid] ?: 0) + delta
            }

            else -> Unit
        }
    }
    for ((pid, tIn) in inTime) {
        val delta = max(0, nowT - tIn)
        total[pid] = (total[pid] ?: 0) + delta
    }

    return total
}

// Always supply the full game history: earlier substitutions determine the lineup
// at the start of a selected period. Only scoring is restricted to that period.
fun computePlusMinusByPlayer(
    events: List<LiveEvent>,
    selectedPeriod: Int? = null
): Map<Long, Int> {
    val pm = mutableMapOf<Long, Int>()
    val onCourt = linkedSetOf<Long>()

    val sorted = events.sortedWith(
        compareBy<LiveEvent>({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder }, { it.orderKey })
    )

    fun deltaPoints(type: EventType) = when (type) {
        EventType.TWO_MADE -> 2
        EventType.THREE_MADE -> 3
        EventType.FT_MADE -> 1
        EventType.OPP_TWO_MADE -> -2
        EventType.OPP_THREE_MADE -> -3
        EventType.OPP_FT_MADE -> -1
        else -> 0
    }

    for (e in sorted) {
        when (e.type) {
            EventType.SUB_IN -> e.playerId?.let { onCourt.add(it); pm.putIfAbsent(it, 0) }
            EventType.SUB_OUT -> e.playerId?.let { onCourt.remove(it) }
            else -> {
                if (selectedPeriod != null && e.period != selectedPeriod) continue
                val delta = deltaPoints(e.type)
                if (delta != 0) {
                    onCourt.forEach { pid -> pm[pid] = (pm[pid] ?: 0) + delta }
                }
            }
        }
    }

    return pm
}


private fun toGameElapsedSec(
    period: Int,
    clockSecRemaining: Int,
    quarterLengthSec: Int
): Int {
    val periodIndex = (period - 1).coerceAtLeast(0)
    val elapsedInQuarter = quarterLengthSec - clockSecRemaining
    return periodIndex * quarterLengthSec + elapsedInQuarter
}

fun formatMinutes(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val mm = s / 60
    val ss = s % 60
    return String.format("%d", mm)
}

fun computeTeamFoulsThisPeriod(
    events: List<LiveEvent>,
    gameId: Long,
    period: Int
): Int {
    return events.count {
        it.gameId == gameId &&
                it.type.isPersonalFoul() &&
                it.period == period
    }
}

fun computeOpponentFoulsThisPeriod(
    events: List<LiveEvent>,
    gameId: Long,
    period: Int
): Int {
    return events.count {
        it.gameId == gameId &&
                it.type in setOf(EventType.OPP_PF, EventType.OPP_TECH_PLAYER) &&
                it.period == period
    }
}


fun formatEvent(t: EventType) = when (t) {
    EventType.FT_MADE -> "FT ✓"
    EventType.FT_MISS -> "FT ✗"
    EventType.TWO_MADE -> "2PT ✓"
    EventType.TWO_MISS -> "2PT ✗"
    EventType.THREE_MADE -> "3PT ✓"
    EventType.THREE_MISS -> "3PT ✗"
    EventType.REB_OFF -> "REB O"
    EventType.REB_DEF -> "REB D"
    EventType.AST, EventType.OPP_AST -> "AST"
    EventType.STL, EventType.OPP_STL -> "STL"
    EventType.TOV, EventType.OPP_TOV -> "TOV"
    EventType.BLK, EventType.OPP_BLK -> "BLK"
    EventType.TECH_PLAYER, EventType.OPP_TECH_PLAYER -> "Technical foul (player)"
    EventType.TECH_BENCH, EventType.OPP_TECH_BENCH -> "Technical foul (bench)"
    EventType.TECH_COACH, EventType.OPP_TECH_COACH -> "Technical foul (coach)"
    EventType.PF -> "PF"
    EventType.PF_DRAWN -> "Foul drawn"
    EventType.SUB_IN -> "IN"
    EventType.SUB_OUT -> "OUT"
    EventType.OPP_TWO_MADE -> "2PT ✓"
    EventType.OPP_THREE_MADE -> "3PT ✓"
    EventType.OPP_FT_MADE -> "FT ✓"
    EventType.OPP_TWO_MISS -> "2PT ✗"
    EventType.OPP_THREE_MISS -> "3PT ✗"
    EventType.OPP_FT_MISS -> "FT ✗"
    EventType.OPP_PF -> "PF"
    EventType.OPP_REB_O -> "REB O"
    EventType.OPP_REB_D -> "REB D"
    EventType.JUMP_BALL -> "Jump ball winner"
    EventType.POSSESSION_AWARD -> "Possession awarded"
    EventType.PERIOD_START -> "Start Q"
    EventType.PERIOD_END -> "End Q"
}

fun formatEventPBP(t: EventType) = when (t) {
    EventType.FT_MADE -> "FT ✓"
    EventType.FT_MISS -> "FT ✗"
    EventType.TWO_MADE -> "2PT ✓"
    EventType.TWO_MISS -> "2PT ✗"
    EventType.THREE_MADE -> "3PT ✓"
    EventType.THREE_MISS -> "3PT ✗"
    EventType.REB_OFF -> "REB O"
    EventType.REB_DEF -> "REB D"
    EventType.AST, EventType.OPP_AST -> "AST"
    EventType.STL, EventType.OPP_STL -> "STL"
    EventType.TOV, EventType.OPP_TOV -> "TOV"
    EventType.BLK, EventType.OPP_BLK -> "BLK"
    EventType.TECH_PLAYER, EventType.OPP_TECH_PLAYER -> "Technical foul (player)"
    EventType.TECH_BENCH, EventType.OPP_TECH_BENCH -> "Technical foul (bench)"
    EventType.TECH_COACH, EventType.OPP_TECH_COACH -> "Technical foul (coach)"
    EventType.PF -> "PF"
    EventType.PF_DRAWN -> "Foul drawn"
    EventType.SUB_IN -> "IN"
    EventType.SUB_OUT -> "OUT"
    EventType.OPP_TWO_MADE -> "2PT ✓"
    EventType.OPP_THREE_MADE -> "3PT ✓"
    EventType.OPP_FT_MADE -> "FT ✓"
    EventType.OPP_TWO_MISS -> "2PT ✗"
    EventType.OPP_THREE_MISS -> "3PT ✗"
    EventType.OPP_FT_MISS -> "FT ✗"
    EventType.OPP_PF -> "PF"
    EventType.OPP_REB_O -> "REB O"
    EventType.OPP_REB_D -> "REB D"
    EventType.JUMP_BALL -> "Jump ball winner"
    EventType.POSSESSION_AWARD -> "Possession awarded"
    EventType.PERIOD_START -> "Start Q"
    EventType.PERIOD_END -> "End Q"
}

fun computeSecondsPlayedForPlayer(
    playerId: Long?,
    events: List<LiveEvent>,
    quarterLengthSec: Int,
    currentPeriod: Int,
    currentClockSecRemaining: Int
): Int {
    val nowT = toGameElapsedSec(
        period = currentPeriod,
        clockSecRemaining = currentClockSecRemaining,
        quarterLengthSec = quarterLengthSec
    )

    val sorted = events.sortedWith(
        compareBy<LiveEvent>({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder }, { it.orderKey })
    )

    var inTime: Int? = null
    var total = 0

    for (e in sorted) {
        if (e.playerId != playerId) continue
        if (e.type != EventType.SUB_IN && e.type != EventType.SUB_OUT) continue

        val t = toGameElapsedSec(e.period, e.clockSecRemaining, quarterLengthSec)
        if (t > nowT) continue

        when (e.type) {
            EventType.SUB_IN -> {
                if (inTime == null) {
                    inTime = t
                }
            }

            EventType.SUB_OUT -> {
                val tIn = inTime ?: continue
                total += max(0, t - tIn)
                inTime = null
            }

            else -> Unit
        }
    }

    if (inTime != null) {
        total += max(0, nowT - inTime)
    }

    return total
}

fun computeSecondsPlayedForPlayerInPeriod(
    playerId: Long?,
    events: List<LiveEvent>,
    period: Int,
    quarterLengthSec: Int,
    currentPeriod: Int = period,
    currentClockSecRemaining: Int = 0
): Int {
    if (period < 1 || period > currentPeriod) return 0
    // Keep previous quarters so an open stint carries across the boundary.
    val throughEnd = computeSecondsPlayedForPlayer(
        playerId, events, quarterLengthSec, period,
        if (period == currentPeriod) currentClockSecRemaining else 0
    )
    val beforeStart = computeSecondsPlayedForPlayer(
        playerId, events, quarterLengthSec, period, quarterLengthSec
    )
    return (throughEnd - beforeStart).coerceAtLeast(0)
}

fun computePlusMinusForPlayer(
    playerId: Long,
    events: List<LiveEvent>,
    selectedPeriod: Int? = null
): Int {
    return computePlusMinusByPlayer(events, selectedPeriod)[playerId] ?: 0
}

fun computeSecondsPlayedForPlayerAfterEnd(
    playerId: Long?,
    events: List<EventEntity>,
    quarterLengthSec: Int,
    currentPeriod: Int,
    currentClockSecRemaining: Int
): Int {
    val nowT = toGameElapsedSec(
        period = currentPeriod,
        clockSecRemaining = currentClockSecRemaining,
        quarterLengthSec = quarterLengthSec
    )

    val sorted = events.sortedWith(
        compareBy<EventEntity>({ it.period }, { -it.clockSecRemaining }, { it.createdAt }, { it.sourceOrder ?: it.id }, { it.remoteId ?: it.id.toString().padStart(20, '0') })
    )

    var inTime: Int? = null
    var total = 0

    for (e in sorted) {
        if (e.playerId != playerId) continue
        if (e.type != EventType.SUB_IN.toString() && e.type != EventType.SUB_OUT.toString()) continue

        val t = toGameElapsedSec(e.period, e.clockSecRemaining, quarterLengthSec)
        if (t > nowT) continue

        when (e.type) {
            EventType.SUB_IN.toString() -> {
                if (inTime == null) {
                    inTime = t
                }
            }

            EventType.SUB_OUT.toString() -> {
                val tIn = inTime ?: continue
                total += max(0, t - tIn)
                inTime = null
            }

            else -> Unit
        }
    }

    if (inTime != null) {
        total += max(0, nowT - inTime)
    }

    return total
}

fun computeSecondsPlayedForPlayerInPeriodAfterEnd(
    playerId: Long?,
    events: List<EventEntity>,
    period: Int,
    quarterLengthSec: Int
): Int {
    if (period < 1) return 0
    val throughEnd = computeSecondsPlayedForPlayerAfterEnd(
        playerId, events, quarterLengthSec, period, 0
    )
    val beforeStart = computeSecondsPlayedForPlayerAfterEnd(
        playerId, events, quarterLengthSec, period, quarterLengthSec
    )
    return (throughEnd - beforeStart).coerceAtLeast(0)
}
