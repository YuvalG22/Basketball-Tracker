package com.example.basketballtracker.features.livegame.ui.components

import com.example.basketballtracker.ui.theme.SportsColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.ShotMeta

@Composable
fun RowScope.MissedShotButton(
    label: String,
    type: EventType,
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean
) {
    Button(
        onClick = { onEvent(type, null) },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .height(40.dp),
        shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                color = if (enabled) SportsColors.OnAccent else SportsColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            Icon(
                Icons.Outlined.Cancel,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (enabled) SportsColors.OnAccent else SportsColors.Muted
            )
        }
    }
}

@Composable
fun RowScope.MadeShotButton(
    label: String,
    type: EventType,
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean
) {
    Button(
        onClick = { onEvent(type, null) },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .height(40.dp),
        shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = SportsColors.Green)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                label,
                color = if (enabled) SportsColors.OnAccent else SportsColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (enabled) SportsColors.OnAccent else SportsColors.Muted
            )
        }
    }
}

@Composable
fun RowScope.ActionButton(
    label: String,
    type: EventType,
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean,
    compact: Boolean = false
) {
    ActionButton(label, onClick = { onEvent(type, null) }, enabled = enabled, compact = compact)
}

@Composable
fun RowScope.ActionButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    compact: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        enabled = enabled,
        contentPadding = if (compact) PaddingValues(horizontal = 4.dp) else ButtonDefaults.ContentPadding,
        modifier = Modifier
            .weight(1f)
            .height(if (compact) 56.dp else 70.dp),
        shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Text(
            text = label,
            color = if (enabled) SportsColors.Text else SportsColors.Muted,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}
