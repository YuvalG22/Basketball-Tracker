package com.example.basketballtracker.features.stats.domain

import com.example.basketballtracker.features.livegame.domain.calculatePir

data class PlayerSeasonStats(
    val playerId: Long,
    val playerName: String,
    val playerNumber: Int,

    val gp: Int,

    val pts: Int,
    val ast: Int,
    val rebTotal: Int,
    val rebDef: Int,
    val rebOff: Int,
    val stl: Int,
    val blk: Int,
    val tov: Int,
    val pf: Int,

    val fgm: Int,
    val fga: Int,
    val threem: Int,
    val threea: Int,
    val ftm: Int,
    val fta: Int,
    val photoUri: String? = null,
    val foulsDrawn: Int = 0,
    val shotsRejected: Int = 0
) {
    val pir get() = calculatePir(pts, rebTotal, ast, stl, blk, foulsDrawn,
        fga - fgm, fta - ftm, tov, shotsRejected, pf)
}
