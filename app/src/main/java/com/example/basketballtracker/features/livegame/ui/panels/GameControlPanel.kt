package com.example.basketballtracker.features.livegame.ui.panels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.LiveEvent
import com.example.basketballtracker.features.livegame.domain.formatEventPBP
import com.example.basketballtracker.features.livegame.domain.withRunningScores
import com.example.basketballtracker.ui.theme.SportsColors
import com.example.basketballtracker.utils.formatClock
import com.example.basketballtracker.utils.formatPlayerName
import com.example.basketballtracker.utils.periodLabel

@Composable
fun PlayByPlayPanel(
    opponentName: String,
    events: List<LiveEvent>,
    playersById: Map<Long, PlayerEntity>,
    isHomeGame: Boolean,
    onDelete: (Long) -> Unit,
    modifier: Modifier,
    deletionEnabled: Boolean = true
) {
    val timeline = remember(events) { events.withRunningScores() }
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            if (timeline.isEmpty()) {
                Text("No events yet", modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyLarge, color = SportsColors.Muted)
            } else {
                PlayByPlayList(timeline, playersById, opponentName, isHomeGame, onDelete,
                    deletionEnabled, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun PlayByPlayList(
    events: List<LiveEvent>,
    playersById: Map<Long, PlayerEntity>,
    opponentName: String,
    isHomeGame: Boolean,
    onDelete: (Long) -> Unit,
    deletionEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var previousIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val ids = events.map { it.id }.toSet()
    LaunchedEffect(ids) {
        if (events.isNotEmpty() && ids.any { it !in previousIds }) listState.scrollToItem(events.lastIndex)
        previousIds = ids
    }
    LazyColumn(state = listState,
        modifier = modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(events, key = { it.id }) { event ->
            PlayByPlayItem(opponentName, event, playersById, isHomeGame,
                onDelete = { onDelete(event.id) }, deletionEnabled = deletionEnabled)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventSyncIcon(status: String) {
    val synced = status == "SYNCED"
    val description = if (synced) "Synced to cloud" else "Not synced to cloud"
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(description) } }, state = rememberTooltipState()) {
        Icon(if (synced) Icons.Outlined.CloudDone else Icons.Outlined.CloudUpload,
            contentDescription = description, modifier = Modifier.size(20.dp),
            tint = if (synced) SportsColors.Green else SportsColors.Orange)
    }
}

@Composable
fun PlayByPlayItem(
    opponentName: String,
    event: LiveEvent,
    playersById: Map<Long, PlayerEntity>,
    isHomeGame: Boolean,
    onDelete: () -> Unit,
    deletionEnabled: Boolean
) {
    val scoring = event.type in setOf(EventType.FT_MADE, EventType.TWO_MADE, EventType.THREE_MADE,
        EventType.OPP_FT_MADE, EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE)
    val actor = if (event.type.isOpponentEvent()) opponentName
        else event.playerId?.let { playersById[it] }?.let { "#${it.number} ${it.name}" } ?: "Team"
    val label = when (event.type) {
        EventType.PERIOD_START -> "Period started"
        EventType.PERIOD_END -> "Period ended"
        else -> formatEventPBP(event.type)
    }
    val assist = event.assistedByPlayerId?.let { playersById[it]?.name }?.let(::formatPlayerName)
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("game-event-${event.id}"),
        colors = CardDefaults.outlinedCardColors(containerColor = if (scoring) SportsColors.Raised else SportsColors.Surface),
        border = BorderStroke(1.dp, SportsColors.Line), shape = RoundedCornerShape(4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                    color = SportsColors.Text)
                Text(actor, style = MaterialTheme.typography.bodyMedium, color = SportsColors.Muted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                assist?.let { Text("Assist: $it", style = MaterialTheme.typography.bodySmall,
                    color = SportsColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (scoring && event.teamScoreAtEvent != null && event.opponentScoreAtEvent != null) {
                val left = if (isHomeGame) event.teamScoreAtEvent else event.opponentScoreAtEvent
                val right = if (isHomeGame) event.opponentScoreAtEvent else event.teamScoreAtEvent
                Text("$left - $right", modifier = Modifier.width(60.dp),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, color = SportsColors.Text)
            } else Spacer(Modifier.width(60.dp))
            Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(periodLabel(event.period), style = MaterialTheme.typography.bodySmall, color = SportsColors.Muted)
                Text(formatClock(event.clockSecRemaining), style = MaterialTheme.typography.bodyMedium,
                    color = SportsColors.Muted)
            }
            EventSyncIcon(event.syncStatus)
            IconButton(onClick = onDelete, enabled = deletionEnabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete event ${event.id}",
                    tint = if (deletionEnabled) MaterialTheme.colorScheme.error else SportsColors.Muted)
            }
        }
    }
}
