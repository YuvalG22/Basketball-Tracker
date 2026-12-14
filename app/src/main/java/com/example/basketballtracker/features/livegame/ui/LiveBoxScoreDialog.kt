package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.features.livegame.domain.PlayerBox
import com.example.basketballtracker.features.livegame.domain.formatMinutes
import com.example.basketballtracker.features.summary.ui.BoxScoreCard
import com.example.basketballtracker.features.summary.ui.GameSummaryPlayerRowUi
import com.example.basketballtracker.features.summary.ui.buildTeamTotals
import com.example.basketballtracker.features.summary.ui.detectStartersByCreatedAt

@Composable
internal fun LiveBoxScoreDialog(
    state: LiveUiState,
    box: Map<Long, PlayerBox>,
    onClose: () -> Unit,
) {
    val rows = remember(state.players, state.events, box, state.secondsPlayedById, state.plusMinusById) {
        val starters = detectStartersByCreatedAt(state.events)
        state.players.map { player ->
            val stats = box[player.id] ?: PlayerBox(player.id)
            GameSummaryPlayerRowUi(
                playerId = player.id, playerName = player.name, playerNumber = player.number,
                photoUri = player.photoUri, isStarter = player.id in starters,
                min = formatMinutes(state.secondsPlayedById[player.id] ?: 0),
                pts = stats.pts, reb = stats.rebTotal, ast = stats.ast,
                rebDef = stats.rebDef, rebOff = stats.rebOff, stl = stats.stl, blk = stats.blk,
                fgm = stats.fgm, fga = stats.fga, threem = stats.threem, threea = stats.threea,
                ftm = stats.ftm, fta = stats.fta, tov = stats.tov, pf = stats.pf, pir = stats.pir,
                plusMinus = state.plusMinusById[player.id] ?: 0,
            )
        }
    }
    val totals = remember(box, state.secondsPlayedById) {
        buildTeamTotals(box.values.toList(), state.secondsPlayedById)
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(12.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Game stats", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    BoxScoreCard(rows = rows, teamTotals = totals)
                }
            }
        }
    }
}
