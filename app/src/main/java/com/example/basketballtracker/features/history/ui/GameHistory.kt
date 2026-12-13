package com.example.basketballtracker.features.history.ui

import com.example.basketballtracker.utils.englishTeamName
import com.example.basketballtracker.ui.theme.SportsColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.GameEntity
import com.example.basketballtracker.features.history.state.GamesHistoryViewModel
import com.example.basketballtracker.features.summary.ui.SummaryTopBar

private val HistoryAccent: androidx.compose.ui.graphics.Color
    @Composable get() = SportsColors.Accent

@Composable
fun GamesHistoryScreen(
    vm: GamesHistoryViewModel,
    onGameClick: (Long) -> Unit,
    onBack: () -> Unit
) {
    val history by vm.history.collectAsState()
    val games = history.games

    var deleteGameId by remember { mutableStateOf<Long?>(null) }
    var deleteGameTitle by remember { mutableStateOf("") }

    if (deleteGameId != null) {
        AlertDialog(
            onDismissRequest = { deleteGameId = null },
            title = { Text("Delete game?") },
            text = { Text("Are you sure you want to delete $deleteGameTitle?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteGame(deleteGameId!!)
                        deleteGameId = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteGameId = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.systemBars
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(0.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                SummaryTopBar(
                    "GAME HISTORY",
                    "Review previous games and box scores",
                    onBack
                )
                Spacer(modifier = Modifier.height(16.dp))
                HistorySeasonSelector(history.selectedSeason, history.seasons, vm::selectSeason)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
//                item {
//                    SummaryTopBar(
//                        "GAME HISTORY",
//                        "Review previous games and box scores",
//                        onBack
//                    )
//                }

                    if (games.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = history.selectedSeason?.let { "No games in season $it" } ?: "No games yet",
                                    color = SportsColors.Muted
                                )
                            }
                        }
                    } else {
                        items(games, key = { it.id }) { game ->
                            GameHistoryCard(
                                game = game,
                                onClick = { onGameClick(game.id) },
                                onDeleteClick = {
                                    deleteGameId = game.id
                                    deleteGameTitle =
                                        "vs ${englishTeamName(game.opponentName)} (Round ${game.roundNumber})"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistorySeasonSelector(selectedSeason: String?, seasons: List<String>, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        OutlinedButton(onClick = { expanded = true }) {
            Text("Season: ${selectedSeason ?: "All seasons"}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("All seasons") }, onClick = {
                onSelect(null)
                expanded = false
            })
            seasons.forEach { season ->
                DropdownMenuItem(text = { Text(season) }, onClick = {
                    onSelect(season)
                    expanded = false
                })
            }
        }
    }
}

@Composable
fun GameHistoryCard(
    game: GameEntity,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isHome = game.isHomeGame
    val isWin = game.teamScore > game.opponentScore

    val resultText = when {
        isWin -> "WIN"
        else -> "LOSS"
    }

    val date = remember(game.createdAt) {
        java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
            .format(java.util.Date(game.createdAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ResultBadge(resultText)

                Spacer(Modifier.width(10.dp))

                val titleRegSeason = if(!game.isPlayoff) "Regular Season Round ${game.roundNumber}" else ""
                val titlePlayoff = if(game.isPlayoff) "Playoffs ${formatStage(game.playoffStage)} Game ${game.playoffGameNumber}" else ""

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (game.isPlayoff) titlePlayoff else titleRegSeason,
                        color = SportsColors.Text,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(date, color = SportsColors.Muted, style = MaterialTheme.typography.bodySmall)
                }

                IconButton(onClick = onDeleteClick) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete game",
                        tint = SportsColors.Muted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TeamScoreBlock(
                    teamName = if (isHome) "Afeka" else englishTeamName(game.opponentName),
                    score = if (isHome) game.teamScore else game.opponentScore,
                    isWinner = isWin && isHome || !isWin && !isHome,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = "VS",
                    color = SportsColors.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                TeamScoreBlock(
                    teamName = if (isHome) englishTeamName(game.opponentName) else "Afeka",
                    score = if (isHome) game.opponentScore else game.teamScore,
                    isWinner = !isWin && isHome || isWin && !isHome,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun TeamScoreBlock(
    teamName: String,
    score: Int,
    isWinner: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                RoundedCornerShape(4.dp)
            )
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = teamName,
            color = SportsColors.Muted,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = score.toString(),
            color = if (isWinner) HistoryAccent else SportsColors.Muted,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Black
        )

        Text(
            text = if (isWinner) "Winner" else "",
            color = SportsColors.Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun ResultBadge(text: String) {
    Box(
        modifier = Modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (text == "WIN") HistoryAccent else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Black
        )
    }
}

@Composable
fun ResultScoreBadge(text: String, teamScore: Int, opponentScore: Int) {
    Box(
        modifier = Modifier
            .background(
                if (text == "W") HistoryAccent else MaterialTheme.colorScheme.error,
                RoundedCornerShape(4.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$text $teamScore - $opponentScore",
            color = if (text == "W") SportsColors.OnAccent else SportsColors.OnRed,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Black,
        )
    }
}

@Composable
fun MiniGameInfo(
    label: String,
    value: String
) {
    Column {
        Text(
            text = label,
            color = SportsColors.Muted,
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            text = value,
            color = HistoryAccent,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Black
        )
    }
}

fun marginText(teamScore: Int, opponentScore: Int): String {
    val diff = teamScore - opponentScore
    return when {
        diff > 0 -> "+$diff"
        diff < 0 -> diff.toString()
        else -> "0"
    }
}

fun formatStage(stage: String?): String? {
    return when (stage) {
        "QUARTER_FINAL" -> "Quarter Final"
        "SEMI_FINAL" -> "Semi Final"
        else -> stage
    }
}


