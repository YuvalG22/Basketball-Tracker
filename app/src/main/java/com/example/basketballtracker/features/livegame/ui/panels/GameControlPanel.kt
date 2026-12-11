package com.example.basketballtracker.features.livegame.ui.panels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.domain.LiveEvent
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
    onEdit: (Long) -> Unit,
    modifier: Modifier,
    editingEnabled: Boolean = true
) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxSize()) {
            if (events.isEmpty()) {
                Text(
                    "No events yet",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                PlayByPlayList(
                    events, playersById, opponentName, isHomeGame, onEdit,
                    editingEnabled, Modifier.weight(1f)
                )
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
    onEdit: (Long) -> Unit,
    editingEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val cards = remember(events) { actionFeedCards(events) }
    val listState = rememberLazyListState()
    var previousKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val keys = cards.map { it.key }.toSet()
    LaunchedEffect(keys) {
        if (cards.isNotEmpty() && keys.any { it !in previousKeys }) listState.scrollToItem(0)
        previousKeys = keys
    }
    LazyColumn(
        state = listState, modifier = modifier
            .padding(6.dp)
            .testTag("action-feed"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(cards, key = { it.key }) { card ->
            ActionFeedItem(
                opponentName, card, playersById, isHomeGame,
                onEdit = { onEdit(card.first.id) }, editingEnabled = editingEnabled
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventSyncIcon(synced: Boolean) {
    val description = if (synced) "Synced to cloud" else "Not synced to cloud"
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(description) } }, state = rememberTooltipState()
    ) {
        Icon(
            if (synced) Icons.Outlined.CloudDone else Icons.Outlined.CloudUpload,
            contentDescription = description, modifier = Modifier.size(20.dp),
            tint = if (synced) SportsColors.Green else SportsColors.Orange
        )
    }
}

@Composable
fun PlayByPlayItem(
    opponentName: String,
    event: LiveEvent,
    playersById: Map<Long, PlayerEntity>,
    isHomeGame: Boolean,
    onEdit: () -> Unit,
    editingEnabled: Boolean
) {
    ActionFeedItem(
        opponentName, ActionFeedCard("event:${event.id}", listOf(event)),
        playersById, isHomeGame, onEdit, editingEnabled
    )
}

@Composable
private fun ActionFeedItem(
    opponentName: String,
    card: ActionFeedCard,
    playersById: Map<Long, PlayerEntity>,
    isHomeGame: Boolean,
    onEdit: () -> Unit,
    editingEnabled: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val teamColor = if (dark) Color(0xFF70C35D) else Color(0xFF65B957)
    val opponentColor = Color(0xFF8185F5)
    val first = card.first
    val score = card.last
    val left = if (isHomeGame) score.teamScoreAtEvent else score.opponentScoreAtEvent
    val right = if (isHomeGame) score.opponentScoreAtEvent else score.teamScoreAtEvent
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game-event-${first.id}"),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant), shape = RoundedCornerShape(4.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surfaceVariant)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "${periodLabel(first.period)}  \u00b7  ${formatClock(first.clockSecRemaining)}",
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1
            )
            if (left != null && right != null) {
                Text(
                    "$left - $right", style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold, color = colors.onSurface
                )
            }
            IconButton(
                onClick = onEdit,
                enabled = editingEnabled,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Outlined.Edit, contentDescription = "Edit event ${first.id}",
                    tint = if (editingEnabled) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            EventSyncIcon(card.synced)
        }
        HorizontalDivider(color = colors.outlineVariant)
        Column(
            Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                card.title, style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold, color = colors.onSurface
            )
            when (first.turnoverCause) {
                "OUT_OF_BOUNDS" -> Text("Out of bounds", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                "OTHER" -> Text("Other", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            card.rows.forEach { row ->
                val opponent = row.possessionTeam == "opponent" || row.type.isOpponentEvent()
                val actor = if (opponent) opponentName else row.playerId?.let { playersById[it] }
                    ?.let { "${it.number}. ${formatPlayerName(it.name)}" } ?: "Team"
                Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .width(58.dp)
                            .background(if (opponent) opponentColor else teamColor)
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            actionBadge(row.type), style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold, color = Color(0xFF142442), maxLines = 1
                        )
                    }
                    Text(
                        actor,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
