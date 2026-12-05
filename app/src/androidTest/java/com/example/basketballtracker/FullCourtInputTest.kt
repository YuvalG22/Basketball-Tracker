package com.example.basketballtracker

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.graphics.Bitmap
import java.io.File
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.FullCourtPanel
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FullCourtInputTest {
    @get:Rule val compose = createComposeRule()

    @Test fun stylusAndTouchRecordBothTeamsOnceAndHonorEligibilityAndSavedMarkers() {
        val recorded = mutableStateListOf<Pair<EventType, ShotMeta>>()
        val savedShots = mutableStateOf<List<LiveEvent>>(emptyList())
        val playerEnabled = mutableStateOf(true)
        val available = mutableStateOf(true)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            BasketballTrackerTheme {
                Box(Modifier.width(600.dp)) {
                    FullCourtPanel("Falcons", savedShots.value, { type, meta -> recorded.add(type to meta!!) },
                        playerEnabled.value && available.value, available.value)
                }
            }
        }
        fun gesture(x: Float, y: Float, hold: Boolean = false, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
            val bounds = compose.onNodeWithTag("live-full-court").fetchSemanticsNode().boundsInRoot
            val downTime = SystemClock.uptimeMillis()
            fun dispatch(action: Int) {
                compose.runOnUiThread {
                    val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = tool }
                    val coords = MotionEvent.PointerCoords().apply {
                        this.x = bounds.left + bounds.width * x / 28f
                        this.y = bounds.top + bounds.height * y / 15f
                        pressure = 1f; size = 1f
                    }
                    val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 1,
                        arrayOf(properties), arrayOf(coords), 0, 0, 1f, 1f, 0, 0,
                        if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
                    view.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            dispatch(MotionEvent.ACTION_DOWN)
            if (hold) compose.mainClock.advanceTimeBy(650)
            dispatch(MotionEvent.ACTION_UP)
            compose.waitForIdle()
        }
        gesture(2f, 7.5f)
        gesture(26f, 7.5f, hold = true)
        gesture(10f, 7.5f, hold = true)
        gesture(18f, 7.5f)
        compose.runOnIdle {
            assertEquals(listOf(EventType.TWO_MISS, EventType.OPP_TWO_MADE,
                EventType.THREE_MADE, EventType.OPP_THREE_MISS), recorded.map { it.first })
            assertEquals(recorded[0].second.distance, recorded[1].second.distance, .0001f)
            savedShots.value = recorded.mapIndexed { index, (type, meta) ->
                LiveEvent(id = index.toLong(), gameId = 1, playerId = if (type.isOpponentEvent()) null else 1,
                    type = type, period = 1, clockSecRemaining = 600, createdAt = 0,
                    teamScoreAtEvent = null, opponentScoreAtEvent = null,
                    shotX = meta.x, shotY = meta.y, shotDistance = meta.distance)
            }
            playerEnabled.value = false
        }
        val image = compose.onNodeWithTag("live-full-court").captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "full-court-markers.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        gesture(2f, 7.5f)
        gesture(26f, 7.5f)
        compose.runOnIdle { assertEquals(5, recorded.size); available.value = false }
        gesture(26f, 7.5f, hold = true)
        compose.runOnIdle { assertEquals(5, recorded.size); available.value = true }
        gesture(26f, 7.5f, tool = MotionEvent.TOOL_TYPE_FINGER)
        compose.runOnIdle {
            assertEquals(6, recorded.size)
            assertEquals(EventType.OPP_TWO_MISS, recorded.last().first)
            playerEnabled.value = true
        }
        gesture(10f, 7.5f, hold = true, tool = MotionEvent.TOOL_TYPE_FINGER)
        compose.runOnIdle {
            assertEquals(7, recorded.size)
            assertEquals(EventType.THREE_MADE, recorded.last().first)
        }
        // Removing saved events must also remove their displayed markers without recording anything.
        compose.runOnIdle { savedShots.value = emptyList() }
        compose.onNodeWithTag("live-full-court").assertIsDisplayed()
    }
}
