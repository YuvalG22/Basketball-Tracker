package com.example.basketballtracker

import com.example.basketballtracker.core.data.remote.games.FoulDraftSnapshot
import com.example.basketballtracker.core.data.remote.games.LiveHeartbeat
import com.example.basketballtracker.features.livegame.ui.FoulStage
import com.example.basketballtracker.features.livegame.ui.PendingFoulFlow
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class LiveFoulStateTest {
    private val flow = PendingFoulFlow(foulSyncKey = "foul", opponentFoul = true,
        period = 2, clockSecRemaining = 300)
    private fun state(flow: PendingFoulFlow) = FoulDraftSnapshot.parse(Gson().toJson(flow))!!.liveState("Player One")

    @Test fun foulWaitsForTheTabletDecisionAndShooterSelection() {
        for (stage in listOf(FoulStage.RECIPIENT, FoulStage.KIND, FoulStage.DRAWN, FoulStage.COUNT)) {
            assertEquals("waiting", state(flow.copy(stage = stage)).phase)
            assertNull(state(flow.copy(stage = stage)).attempt)
        }
        val choosing = state(flow.copy(stage = FoulStage.SHOOTER, attempts = 2, shooterId = 1))
        assertEquals("shooter", choosing.phase)
        assertNull(choosing.shooterName)
        assertEquals(1, choosing.attempt)
    }

    @Test fun eachAttemptSurvivesDraftSerializationForBothTeams() {
        for (total in 1..3) for (completed in 0 until total) for (opponentFoul in listOf(false, true)) {
            val pending = state(flow.copy(stage = FoulStage.ATTEMPT, attempts = total,
                completed = completed, opponentFoul = opponentFoul, shooterId = 1))
            assertEquals("attempt", pending.phase)
            assertEquals(if (opponentFoul) "team" else "opponent", pending.team)
            assertEquals(completed + 1, pending.attempt)
            assertEquals(total, pending.total)
            assertEquals(if (opponentFoul) "Player One" else null, pending.shooterName)
            assertEquals("foul", pending.foulKey)
        }
    }

    @Test fun resolvedAndUnrelatedDraftsClearPublicProgressEvenWhenGsonOmitsNulls() {
        for (payload in listOf(null, "{", "{}", """{"missSyncKey":"miss"}""",
            Gson().toJson(flow.copy(stage = FoulStage.ATTEMPT, attempts = 2, completed = 2)))) {
            assertNull(FoulDraftSnapshot.parse(payload))
        }
        val json = Gson().toJsonTree(LiveHeartbeat(1, 500, false, 7)).asJsonObject
        assertFalse(json.has("foulState"))
        assertTrue(json["foulStateRecorded"].asBoolean)
    }
}
