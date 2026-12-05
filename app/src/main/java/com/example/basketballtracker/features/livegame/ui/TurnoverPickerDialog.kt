package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.ui.components.PlayerChoiceGrid
import com.example.basketballtracker.features.livegame.ui.components.PickerActionButton
import com.example.basketballtracker.features.livegame.ui.components.SavingIndicator
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun TurnoverPickerDialog(
    pending: PendingTurnover,
    players: List<PlayerEntity>,
    onCause: (TurnoverCause) -> Unit,
    onStealer: (Long) -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    saving: Boolean,
    error: String?
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onCancel() },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = SportsColors.Surface,
        titleContentColor = SportsColors.Text,
        textContentColor = SportsColors.Text,
        title = { Text(if (pending.choosingStealer) "Who stole the ball?" else "Turnover",
            style = if (pending.choosingStealer) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (pending.choosingStealer) 4.dp else 10.dp)) {
                if (pending.choosingStealer) {
                    if (players.isEmpty()) Text("No players on court")
                    PlayerChoiceGrid(players, onStealer, enabled = !saving)
                } else {
                    Text("What caused the turnover?")
                    PickerActionButton("Steal", onClick = { onCause(TurnoverCause.STEAL) }, enabled = !saving)
                    PickerActionButton("Out of bounds", onClick = { onCause(TurnoverCause.OUT_OF_BOUNDS) }, enabled = !saving)
                    PickerActionButton("Other", onClick = { onCause(TurnoverCause.OTHER) }, enabled = !saving)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { SavingIndicator(saving) },
        dismissButton = {
            Row {
                if (pending.choosingStealer) TextButton(onClick = onBack, enabled = !saving,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
                TextButton(onClick = onCancel, enabled = !saving,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel turnover") }
            }
        }
    )
}
