package com.example.basketballtracker

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.basketballtracker.features.livegame.ui.components.SavingIndicator
import org.junit.Rule
import org.junit.Test

class SavingIndicatorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun indicatorAppearsOnlyForLongSavesAndResetsForEachSave() {
        val saving = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { SavingIndicator(saving.value) }
        compose.runOnIdle { saving.value = true }
        compose.mainClock.advanceTimeBy(100)
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(100)
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        compose.runOnIdle { saving.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
        compose.runOnIdle { saving.value = true }
        compose.mainClock.advanceTimeBy(50)
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
        compose.runOnIdle { saving.value = false }
        compose.mainClock.advanceTimeBy(200)
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
    }
}
