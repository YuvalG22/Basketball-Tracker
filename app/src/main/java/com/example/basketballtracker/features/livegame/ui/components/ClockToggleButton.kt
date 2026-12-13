package com.example.basketballtracker.features.livegame.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun ClockToggleButton(
    isRunning: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    ClockActionButton(
        label = if (isRunning) "Pause clock" else "Start clock",
        icon = if (isRunning) Icons.Default.PauseCircleOutline else Icons.Default.PlayCircleOutline,
        color = if (isRunning) SportsColors.Orange else SportsColors.Green,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier)
}

@Composable
fun NextPeriodButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SportsColors.Green),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = SportsColors.Green,
            contentColor = SportsColors.OnGreen,
            disabledContainerColor = SportsColors.Green.copy(alpha = 0.15f),
            disabledContentColor = SportsColors.Muted)
    ) {
        Text("Next period", fontSize = 18.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun ClockActionButton(
    label: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier
) {
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (enabled) color else SportsColors.Muted),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = if (color == SportsColors.Green) SportsColors.OnGreen else SportsColors.OnAccent,
            disabledContainerColor = color.copy(alpha = 0.15f),
            disabledContentColor = SportsColors.Muted)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, modifier = Modifier.weight(1f), fontSize = 18.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}
