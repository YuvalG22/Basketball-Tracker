package com.example.basketballtracker.features.livegame.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun PlayerChoiceButton(
    player: PlayerEntity,
    onClick: () -> Unit,
    enabled: Boolean = true,
    prefix: String = "",
    separator: String = " "
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        border = BorderStroke(1.dp, if (enabled) SportsColors.Accent.copy(alpha = 0.4f) else SportsColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SportsColors.Raised,
            contentColor = SportsColors.Text,
            disabledContainerColor = SportsColors.Background,
            disabledContentColor = SportsColors.Muted)
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                buildAnnotatedString {
                    append(prefix)
                    withStyle(SpanStyle(color = if (enabled) SportsColors.Accent else SportsColors.Muted,
                        fontWeight = FontWeight.ExtraBold)) { append("#${player.number}") }
                    append(separator)
                    append(player.name)
                },
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PickerActionButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    color: Color = SportsColors.Muted
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        border = BorderStroke(1.dp, if (enabled) color.copy(alpha = 0.5f) else SportsColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = color.copy(alpha = 0.08f),
            contentColor = color,
            disabledContainerColor = SportsColors.Background,
            disabledContentColor = SportsColors.Muted)
    ) { Text(label, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold) }
}
