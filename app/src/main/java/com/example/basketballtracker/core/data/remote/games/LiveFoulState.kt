package com.example.basketballtracker.core.data.remote.games

import com.google.gson.Gson

/** Public recording progress, separate from completed statistical events. */
data class LiveFoulState(
    val phase: String,
    val team: String,
    val period: Int,
    val foulKey: String,
    val attempt: Int? = null,
    val total: Int? = null,
    val shooterName: String? = null
)

internal data class FoulDraftSnapshot(
    val flowKind: String? = null,
    val stage: String? = null,
    val opponentFoul: Boolean = false,
    val period: Int = 0,
    val foulSyncKey: String = "",
    val shooterId: Long? = null,
    val attempts: Int = 0,
    val completed: Int = 0
) {
    fun liveState(shooterName: String?) = LiveFoulState(
        phase = when (stage) { "ATTEMPT" -> "attempt"; "SHOOTER" -> "shooter"; else -> "waiting" },
        team = if (opponentFoul) "team" else "opponent",
        period = period,
        foulKey = foulSyncKey,
        attempt = if (attempts > 0) completed + 1 else null,
        total = attempts.takeIf { it > 0 },
        shooterName = if (opponentFoul && stage != "SHOOTER") shooterName else null
    )

    companion object {
        fun parse(payload: String?): FoulDraftSnapshot? {
            if (payload == null) return null
            return runCatching { Gson().fromJson(payload, FoulDraftSnapshot::class.java) }.getOrNull()
                ?.takeIf { it.flowKind == "FOUL_V1" && it.period > 0 &&
                    it.stage in setOf("RECIPIENT", "KIND", "DRAWN", "COUNT", "SHOOTER", "ATTEMPT") &&
                    (it.stage !in setOf("SHOOTER", "ATTEMPT") ||
                        (it.attempts in 1..3 && it.completed in 0 until it.attempts)) }
        }
    }
}
