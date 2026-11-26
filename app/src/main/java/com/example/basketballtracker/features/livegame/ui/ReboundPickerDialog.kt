package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.ui.components.SavingIndicator
import com.example.basketballtracker.features.livegame.ui.components.PlayerChoiceButton
import com.example.basketballtracker.features.livegame.ui.components.PickerActionButton
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun ReboundPickerDialog(
    players: List<PlayerEntity>,
    opponentMiss: Boolean,
    onPlayerRebound: (Long) -> Unit,
    onOpponentRebound: () -> Unit,
    onOutOfBounds: () -> Unit,
    onClose: () -> Unit,
    saving: Boolean = false,
    error: String? = null
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onClose() },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = SportsColors.Surface,
        titleContentColor = SportsColors.Text,
        textContentColor = SportsColors.Text,
        shape = RoundedCornerShape(4.dp),
        title = { Text("Rebound?", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (opponentMiss) "Defensive rebound" else "Offensive rebound",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, color = SportsColors.Accent)
                if (players.isEmpty()) Text("No players on court")
                players.forEach { player ->
                    PlayerChoiceButton(player, onClick = { onPlayerRebound(player.id) }, enabled = !saving)
                }
                PickerActionButton(if (opponentMiss) "Opponent offensive rebound" else "Opponent defensive rebound",
                    onClick = onOpponentRebound, enabled = !saving, color = SportsColors.Red)
                PickerActionButton("Out of bounds", onClick = onOutOfBounds, enabled = !saving, color = SportsColors.Orange)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { SavingIndicator(saving) },
        dismissButton = {
            TextButton(onClick = onClose, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close without rebound", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SportsColors.Muted)
            }
        }
    )
}
