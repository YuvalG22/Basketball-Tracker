package com.example.basketballtracker.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Shared with basketball-stats-web/src/index.css. Shot outcomes stay separate from team colors. */
@Immutable
data class SportsPalette(
    val Background: Color,
    val Surface: Color,
    val Raised: Color,
    val Line: Color,
    val Text: Color,
    val Muted: Color,
    val Accent: Color,
    val OnAccent: Color,
    val Orange: Color,
    val Green: Color,
    val Red: Color,
    val Team: Color,
    val Opponent: Color,
    val TeamText: Color,
    val OpponentText: Color,
    val Hero: Color,
    val HeroMuted: Color,
    val BoxScoreStripe: Color,
    val BoxScoreSection: Color,
) {
    val Blue: Color get() = Accent
    val OnGreen: Color get() = Color.White
    val OnRed: Color get() = Color.White
    // Court markers use the light theme's outcome colors on the same parquet in either theme.
    val ShotMade: Color get() = LightSportsPalette.Green
    val ShotMissed: Color get() = LightSportsPalette.Red
}

internal val LightSportsPalette = SportsPalette(
    Background = Color(0xFFF2F6FC), Surface = Color.White, Raised = Color(0xFFE8F0FF),
    Line = Color(0xFFD2DEEF), Text = Color(0xFF142442), Muted = Color(0xFF536781),
    Accent = Color(0xFF165DDB), OnAccent = Color.White, Orange = Color(0xFFC44F08),
    Green = Color(0xFF00843D), Red = Color(0xFFCC253D),
    Team = Color(0xFF65B957), Opponent = Color(0xFF8185F5),
    TeamText = Color(0xFF00843D), OpponentText = Color(0xFF6254B6),
    Hero = Color(0xFF142442), HeroMuted = Color(0xFFCEDAF0),
    BoxScoreStripe = Color(0xFFF1F7FF), BoxScoreSection = Color(0xFFC7DCF5),
)

internal val DarkSportsPalette = SportsPalette(
    Background = Color(0xFF101114), Surface = Color(0xFF1B1D21), Raised = Color(0xFF25282E),
    Line = Color(0xFF353941), Text = Color(0xFFF1F3F7), Muted = Color(0xFFA8AFBC),
    Accent = Color(0xFF77B7FF), OnAccent = Color(0xFF101114), Orange = Color(0xFFF3AA68),
    Green = LightSportsPalette.Green, Red = LightSportsPalette.Red,
    Team = Color(0xFF3683E8), Opponent = Color(0xFFE19B52),
    TeamText = Color(0xFF77B7FF), OpponentText = Color(0xFFF3AA68),
    Hero = Color(0xFF25282E), HeroMuted = Color(0xFFA8AFBC),
    BoxScoreStripe = Color(0xFF202329), BoxScoreSection = Color(0xFF29374B),
)

internal val LocalSportsPalette = staticCompositionLocalOf { LightSportsPalette }

/** Reading the palette in composition makes every custom control follow the selected theme. */
val SportsColors: SportsPalette
    @Composable @ReadOnlyComposable get() = LocalSportsPalette.current
