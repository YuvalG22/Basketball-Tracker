package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.platform.testTag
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
    error: String? = null,
    choosingBlocker: Boolean = false,
    onBlock: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onClose() },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = SportsColors.Surface,
        titleContentColor = SportsColors.Text,
        textContentColor = SportsColors.Text,
        shape = RoundedCornerShape(4.dp),
        title = { Text(if (choosingBlocker) "Block?" else "Rebound?", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).testTag("rebound-options"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onBlock != null && !choosingBlocker) {
                    PickerActionButton("Block", onClick = onBlock, enabled = !saving, color = SportsColors.Accent, compact = true)
                }
                Text(if (choosingBlocker) "Who blocked the shot?" else if (opponentMiss) "Defensive rebound" else "Offensive rebound",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SportsColors.Accent)
                if (players.isEmpty()) Text("No players on court")
                players.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { player ->
                            PlayerChoiceButton(player, onClick = { onPlayerRebound(player.id) }, enabled = !saving,
                                compact = true, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (!choosingBlocker) {
                    PickerActionButton(if (opponentMiss) "Opponent offensive rebound" else "Opponent defensive rebound",
                        onClick = onOpponentRebound, enabled = !saving, color = SportsColors.Red, compact = true)
                    PickerActionButton("Out of bounds", onClick = onOutOfBounds, enabled = !saving, color = SportsColors.Orange, compact = true)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { SavingIndicator(saving) },
        dismissButton = {
            TextButton(onClick = onClose, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (choosingBlocker) "Back to rebound" else "Close without rebound", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = SportsColors.Muted)
            }
        }
    )
}
