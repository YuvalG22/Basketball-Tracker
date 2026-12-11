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
import com.example.basketballtracker.features.livegame.domain.PlayerBox
import com.example.basketballtracker.features.livegame.ui.components.*
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun FoulFlowDialog(
    flow: PendingFoulFlow,
    players: List<PlayerEntity>,
    box: Map<Long, PlayerBox>,
    opponentName: String,
    onKind: (Boolean) -> Unit,
    onDrawn: (Long?) -> Unit,
    onCount: (Int) -> Unit,
    onShooter: (Long) -> Unit,
    onAttempt: (Boolean) -> Unit,
    onChangeShooter: () -> Unit,
    onTechnicalRecipient: (String, Long?) -> Unit,
    onCancel: () -> Unit,
    saving: Boolean,
    error: String?,
    onOffensiveFoul: () -> Unit = {},
    roster: List<PlayerEntity> = players
) {
    val title = when (flow.stage) {
        FoulStage.RECIPIENT -> "Who received the technical foul?"
        FoulStage.KIND -> "Foul type"
        FoulStage.DRAWN -> "Who drew the foul?"
        FoulStage.COUNT -> "Free throws"
        FoulStage.SHOOTER -> "Who is shooting?"
        FoulStage.ATTEMPT -> "Attempt ${flow.completed + 1} of ${flow.attempts}"
    }
    val compact = flow.stage == FoulStage.DRAWN || flow.stage == FoulStage.SHOOTER ||
        (flow.stage == FoulStage.RECIPIENT && !flow.opponentFoul)
    AlertDialog(
        onDismissRequest = { if (!saving) onCancel() },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(title, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)) {
                Text(if (flow.technical) { if (flow.opponentFoul) "Opponent technical foul" else "Our technical foul" }
                    else if (flow.opponentFoul) "Opponent foul - our team receives the foul"
                    else "Our foul - $opponentName receives the foul")
                when (flow.stage) {
                    FoulStage.RECIPIENT -> {
                        PickerActionButton("Bench", { onTechnicalRecipient("BENCH", null) }, !saving, compact = compact)
                        PickerActionButton("Coach", { onTechnicalRecipient("COACH", null) }, !saving, compact = compact)
                        if (flow.opponentFoul) PickerActionButton("Opponent player", { onTechnicalRecipient("PLAYER", null) }, !saving)
                        else PlayerChoiceGrid(roster, { onTechnicalRecipient("PLAYER", it) }, !saving)
                    }
                    FoulStage.KIND -> {
                        PickerActionButton("Shooting foul", { onKind(true) }, !saving)
                        PickerActionButton("Normal foul", { onKind(false) }, !saving)
                        PickerActionButton("Offensive foul", onOffensiveFoul, !saving)
                    }
                    FoulStage.DRAWN -> {
                        if (players.isEmpty()) Text("No players on court")
                        PlayerChoiceGrid(players, { onDrawn(it) }, !saving)
                        PickerActionButton("Skip player", { onDrawn(null) }, !saving, compact = true)
                    }
                    FoulStage.COUNT -> {
                        if (!flow.shooting || flow.technical) PickerActionButton("No free throws", { onCount(0) }, !saving)
                        (1..if (flow.technical) 1 else 3).forEach { count ->
                            PickerActionButton("$count free throw${if (count == 1) "" else "s"}", { onCount(count) }, !saving)
                        }
                    }
                    FoulStage.SHOOTER -> {
                        val eligible = players.filter { (box[it.id]?.pf ?: 0) < 5 }
                        val default = eligible.firstOrNull { it.id == flow.shooterId }
                        val ordered = listOfNotNull(default) + eligible.filter { it.id != default?.id }
                        PlayerChoiceGrid(ordered, onShooter, !saving,
                            prefix = { if (it.id == default?.id) "Shoot with " else "" })
                        if (eligible.isEmpty()) Text("No eligible shooters on court. Cancel to update the lineup.")
                    }
                    FoulStage.ATTEMPT -> {
                        val shooter = players.firstOrNull { it.id == flow.shooterId }
                        Text(if (flow.opponentFoul) "Our team: #${shooter?.number} ${shooter?.name.orEmpty()}"
                            else "$opponentName shooting")
                        if (flow.opponentFoul && flow.completed == 0) {
                            TextButton(onClick = onChangeShooter, enabled = !saving) {
                                Text("Change shooter", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        PickerActionButton("Made", { onAttempt(true) }, !saving, color = SportsColors.Green)
                        PickerActionButton("Missed", { onAttempt(false) }, !saving, color = SportsColors.Red)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { SavingIndicator(saving) },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !saving) { Text("Cancel remaining steps") }
        }
    )
}
