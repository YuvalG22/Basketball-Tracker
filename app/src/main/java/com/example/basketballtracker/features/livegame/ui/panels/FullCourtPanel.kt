package com.example.basketballtracker.features.livegame.ui.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.R
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.ui.theme.SportsColors
import com.example.basketballtracker.utils.calculateShotDistance

/** Court units: 28 along the screen, 15 across. Stored shots retain the original 15 x 14 frame. */
internal data class CourtShot(val opponent: Boolean, val meta: ShotMeta) {
    fun eventType(made: Boolean): EventType {
        val three = isThreePointShot(meta.x, meta.y)
        return when {
            opponent && three -> if (made) EventType.OPP_THREE_MADE else EventType.OPP_THREE_MISS
            opponent -> if (made) EventType.OPP_TWO_MADE else EventType.OPP_TWO_MISS
            three -> if (made) EventType.THREE_MADE else EventType.THREE_MISS
            else -> if (made) EventType.TWO_MADE else EventType.TWO_MISS
        }
    }
}

internal fun courtShotAt(x: Float, y: Float): CourtShot {
    val opponent = x >= 14f
    val localX = if (opponent) y else 15f - y
    val localY = if (opponent) 28f - x else x
    return CourtShot(opponent, ShotMeta(localX, localY, calculateShotDistance(localX, localY)))
}

internal fun courtPosition(x: Float, y: Float, opponent: Boolean): Offset =
    if (opponent) Offset(28f - y, x) else Offset(y, 15f - x)

internal fun locatedFieldGoals(events: List<LiveEvent>): List<LiveEvent> = events.filter {
    (it.type.isShotEvent() || it.type in setOf(EventType.OPP_TWO_MADE, EventType.OPP_TWO_MISS,
        EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS)) &&
        it.shotX?.let { x -> x.isFinite() && x in 0f..15f } == true &&
        it.shotY?.let { y -> y.isFinite() && y in 0f..14f } == true
}

@Composable
fun FullCourtPanel(
    opponentName: String,
    events: List<LiveEvent>,
    onEvent: (EventType, ShotMeta?) -> Unit,
    playerEnabled: Boolean,
    opponentEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val shots = remember(events) { locatedFieldGoals(events) }
    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentPlayerEnabled by rememberUpdatedState(playerEnabled)
    val currentOpponentEnabled by rememberUpdatedState(opponentEnabled)
    val haptic = LocalHapticFeedback.current
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            val courtWidth = minOf(maxWidth, maxHeight * (28f / 15f))
            Box(
                Modifier.width(courtWidth).height(courtWidth / (28f / 15f)).testTag("live-full-court")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            if (size.width == 0 || size.height == 0) return@awaitEachGesture
                            val shot = courtShotAt(down.position.x / size.width * 28f, down.position.y / size.height * 15f)
                            fun enabled() = if (shot.opponent) currentOpponentEnabled else currentPlayerEnabled
                            if (!enabled()) return@awaitEachGesture
                            down.consume()
                            // Cancellation is distinct from a release: scrolling or leaving the court records nothing.
                            var released = false
                            val made = withTimeoutOrNull(500L) {
                                released = waitForUpOrCancellation()?.also { it.consume() } != null
                            } == null
                            if ((made || released) && enabled()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnEvent(shot.eventType(made), shot.meta)
                            }
                            if (made) waitForUpOrCancellation()
                        }
                    }, contentAlignment = Alignment.Center
            ) {
                Image(painterResource(R.drawable.full_court_original_parquet),
                    contentDescription = "Full court: our team left, opponent right",
                    modifier = Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
                val shotColors = SportsColors
                Canvas(Modifier.matchParentSize()) {
                    shots.forEach { shot ->
                        val point = courtPosition(shot.shotX!!, shot.shotY!!, shot.type.isOpponentEvent())
                        val center = Offset(point.x / 28f * size.width, point.y / 15f * size.height)
                        val made = shot.type in setOf(EventType.TWO_MADE, EventType.THREE_MADE,
                            EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE)
                        if (made) drawCircle(shotColors.ShotMade, 10f, center, style = Stroke(6f))
                        else {
                            drawLine(shotColors.ShotMissed, center - Offset(10f, 10f), center + Offset(10f, 10f), 6f)
                            drawLine(shotColors.ShotMissed, center + Offset(-10f, 10f), center + Offset(10f, -10f), 6f)
                        }
                    }
                }
            }
        }
    }
}
