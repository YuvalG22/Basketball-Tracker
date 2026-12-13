package com.example.basketballtracker

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.basketballtracker.features.home.ui.HomeContent
import com.example.basketballtracker.features.home.ui.HomeState
import com.example.basketballtracker.ui.theme.AppTheme
import com.example.basketballtracker.ui.theme.AppThemeSelector
import com.example.basketballtracker.ui.theme.BasketballTrackerTheme
import com.example.basketballtracker.ui.theme.SportsColors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ThemeSwitchingTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var preferences: SharedPreferences
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun preparePreferences() {
        preferences = context.getSharedPreferences("theme-switching-test", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @After fun clearPreferences() {
        preferences.edit().clear().commit()
    }

    @Test fun homeSelectorRecolorsCustomAndMaterialSurfacesWithoutResettingContent() {
        var materialBackground = Color.Unspecified
        compose.setContent {
            AppTheme(preferences) {
                var count by remember { mutableIntStateOf(0) }
                val background = MaterialTheme.colorScheme.background
                SideEffect { materialBackground = background }
                Column(Modifier.width(360.dp)) {
                    Button(onClick = { count++ }) { Text("Local state: $count") }
                    Box(Modifier.weight(1f).testTag("home-background")) {
                        HomeContent(HomeState(loading = false), onSync = {}, onNewGame = {},
                            onContinue = {}, onGameSummary = {}, onHistory = {})
                    }
                }
            }
        }
        compose.onNodeWithTag("theme-light").assertIsSelected()
        compose.onNodeWithText("Local state: 0").performClick()
        compose.onNodeWithTag("theme-dark").performClick().assertIsSelected()
        compose.onNodeWithText("Local state: 1").assertIsDisplayed()
        compose.runOnIdle { assertEquals(Color(0xFF101114), materialBackground) }
        assertEquals(Color(0xFF101114), compose.onNodeWithTag("home-background")
            .captureToImage().toPixelMap()[0, 0])

        compose.onNodeWithTag("theme-light").performClick().assertIsSelected()
        compose.onNodeWithText("Local state: 1").assertIsDisplayed()
        compose.runOnIdle { assertEquals(Color(0xFFF2F6FC), materialBackground) }
        assertEquals(Color(0xFFF2F6FC), compose.onNodeWithTag("home-background")
            .captureToImage().toPixelMap()[0, 0])
    }

    @Test fun homeSelectorRestoresBothChoices() {
        var generation by mutableIntStateOf(0)
        compose.setContent {
            key(generation) {
                AppTheme(preferences) {
                    AppThemeSelector()
                }
            }
        }
        compose.onNodeWithTag("theme-dark").performClick()
        compose.onNodeWithTag("theme-dark").assertIsSelected()
        compose.runOnIdle {
            assertTrue(preferences.getBoolean("dark_theme", false))
            generation++
        }
        compose.onNodeWithTag("theme-dark").assertIsSelected()

        compose.onNodeWithTag("theme-light").performClick()
        compose.runOnIdle {
            assertFalse(preferences.getBoolean("dark_theme", true))
            generation++
        }
        compose.onNodeWithTag("theme-light").assertIsSelected()
    }

    @Test fun sideBySideThemesKeepIndependentPalettes() {
        compose.setContent {
            Row {
                BasketballTrackerTheme(darkTheme = false) {
                    Box(Modifier.size(48.dp).background(SportsColors.Surface).testTag("light-surface"))
                }
                BasketballTrackerTheme(darkTheme = true) {
                    Box(Modifier.size(48.dp).background(SportsColors.Surface).testTag("dark-surface"))
                }
            }
        }
        assertEquals(Color.White, compose.onNodeWithTag("light-surface").captureToImage().toPixelMap()[0, 0])
        assertEquals(Color(0xFF1B1D21), compose.onNodeWithTag("dark-surface").captureToImage().toPixelMap()[0, 0])
    }
}
