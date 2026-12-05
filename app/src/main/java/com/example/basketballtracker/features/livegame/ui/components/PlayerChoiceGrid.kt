package com.example.basketballtracker.features.livegame.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.PlayerEntity

/** Compact rows keep on-court choices and full rosters within the picker body. */
@Composable
fun PlayerChoiceGrid(
    players: List<PlayerEntity>,
    onPlayerSelected: (Long) -> Unit,
    enabled: Boolean = true,
    prefix: (PlayerEntity) -> String = { "" },
    separator: String = " "
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (players.size > 6 && maxWidth >= 400.dp) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            players.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { player ->
                        PlayerChoiceButton(player, { onPlayerSelected(player.id) }, enabled,
                            prefix = prefix(player), separator = separator, compact = true, modifier = Modifier.weight(1f))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
