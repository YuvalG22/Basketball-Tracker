package com.example.basketballtracker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private fun SportsPalette.materialColors(dark: Boolean) =
    (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = Accent, onPrimary = OnAccent,
        primaryContainer = BoxScoreSection, onPrimaryContainer = Text,
        secondary = Orange, onSecondary = OnAccent,
        secondaryContainer = Raised, onSecondaryContainer = Orange,
        tertiary = Green, onTertiary = OnGreen,
        tertiaryContainer = Raised, onTertiaryContainer = Green,
        background = Background, onBackground = Text,
        surface = Surface, onSurface = Text,
        surfaceVariant = Raised, onSurfaceVariant = Muted,
        surfaceTint = Color.Transparent,
        surfaceDim = Background, surfaceBright = Raised,
        surfaceContainerLowest = Background, surfaceContainerLow = Surface,
        surfaceContainer = Surface, surfaceContainerHigh = Raised, surfaceContainerHighest = Raised,
        inverseSurface = Text, inverseOnSurface = Background,
        inversePrimary = if (dark) LightSportsPalette.Accent else DarkSportsPalette.Accent,
        outline = Line, outlineVariant = Line,
        error = Red, onError = OnRed,
        errorContainer = if (dark) Color(0xFF54212A) else Color(0xFFFFD9DF),
        onErrorContainer = if (dark) Color(0xFFFFD9DF) else Color(0xFF721126),
        scrim = Color.Black,
    )

private val DarkColorScheme = DarkSportsPalette.materialColors(dark = true)
private val LightColorScheme = LightSportsPalette.materialColors(dark = false)

@Composable
fun BasketballTrackerTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalSportsPalette provides if (darkTheme) DarkSportsPalette else LightSportsPalette,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(2.dp),
                small = RoundedCornerShape(4.dp),
                medium = RoundedCornerShape(4.dp),
                large = RoundedCornerShape(4.dp),
                extraLarge = RoundedCornerShape(6.dp)
            ),
            content = content
        )
    }
}
