package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.ui.components.SavingIndicator
import com.example.basketballtracker.features.livegame.ui.components.PlayerChoiceGrid
import com.example.basketballtracker.features.livegame.ui.components.PickerActionButton
import com.example.basketballtracker.ui.theme.SportsColors



enum class PeriodFilter { All, Q1, Q2, Q3, Q4, OT, OT1, OT2, OT3, OT4 }

@Composable
fun LiveGameTabletScreen(
    vm: LiveGameViewModel,
    onEndGameNavigate: () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    LiveRecordingContent(vm, onEndGameNavigate)
}

@Composable
fun AssistPickerDialog(
    players: List<PlayerEntity>,
    onNoAssist: () -> Unit,
    onAssistSelected: (Long) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean = false,
    error: String? = null,
    onOpponentAssist: ((Boolean) -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = SportsColors.Surface,
        titleContentColor = SportsColors.Text,
        textContentColor = SportsColors.Text,
        shape = RoundedCornerShape(4.dp),
        title = {
            Column {
                Text(
                    text = if (onOpponentAssist != null) "Assisted?" else "Assist?",
                    fontSize = if (onOpponentAssist == null) 20.sp else 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (onOpponentAssist != null) "Opponent made shot" else "Who passed the ball?",
                    fontSize = if (onOpponentAssist == null) 14.sp else 16.sp,
                    color = SportsColors.Muted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (onOpponentAssist == null) 4.dp else 10.dp)
            ) {
                if (onOpponentAssist != null) {
                    PickerActionButton("Yes", onClick = { onOpponentAssist(true) }, enabled = !saving)
                    PickerActionButton("No", onClick = { onOpponentAssist(false) }, enabled = !saving)
                } else {
                    PlayerChoiceGrid(players, onAssistSelected, enabled = !saving, separator = "  ")
                    PickerActionButton("No assist", onClick = onNoAssist, enabled = !saving, compact = true)
                }
            }
        },
        confirmButton = { SavingIndicator(saving) },
        dismissButton = { Column {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel basket", fontSize = if (onOpponentAssist == null) 14.sp else 18.sp, fontWeight = FontWeight.SemiBold, color = SportsColors.Red)
            }
        } }
    )
}
