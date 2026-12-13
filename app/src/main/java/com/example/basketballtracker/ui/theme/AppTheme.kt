package com.example.basketballtracker.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class ThemePreference(val dark: Boolean, val setDark: (Boolean) -> Unit)
private val LocalThemePreference = staticCompositionLocalOf<ThemePreference?> { null }

/** One preference owner keeps navigation, dialogs and custom drawing on the same theme. */
@Composable
fun AppTheme(preferences: SharedPreferences? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = preferences ?: remember(context) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    }
    var dark by remember(store) { mutableStateOf(store.getBoolean("dark_theme", false)) }
    val preference = ThemePreference(dark) { selected ->
        dark = selected
        store.edit().putBoolean("dark_theme", selected).apply()
    }
    CompositionLocalProvider(LocalThemePreference provides preference) {
        BasketballTrackerTheme(darkTheme = dark, content = content)
    }
}

/** Theme selector for the main screen. */
@Composable
fun AppThemeSelector() {
    val preference = LocalThemePreference.current ?: return
    Surface(
        shape = RoundedCornerShape(12.dp), color = SportsColors.Raised,
        border = BorderStroke(1.dp, SportsColors.Line),
    ) {
        Row(Modifier.selectableGroup().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(false to "Light", true to "Dark").forEach { (dark, label) ->
                val selected = preference.dark == dark
                val foreground = if (selected) SportsColors.OnAccent else SportsColors.Muted
                Row(
                    Modifier.testTag(if (dark) "theme-dark" else "theme-light")
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SportsColors.Accent else SportsColors.Raised)
                        .selectable(selected, role = Role.RadioButton) { preference.setDark(dark) }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (dark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                        contentDescription = null, modifier = Modifier.size(18.dp), tint = foreground)
                    Text(label, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold, color = foreground)
                }
            }
        }
    }
}
