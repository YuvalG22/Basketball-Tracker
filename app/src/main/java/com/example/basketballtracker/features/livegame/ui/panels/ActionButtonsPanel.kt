package com.example.basketballtracker.features.livegame.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.ShotMeta
import com.example.basketballtracker.features.livegame.ui.components.ActionButton

@Composable
fun ActionButtonsPanel(
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier,
    opponentEnabled: Boolean = true,
    selectedPlayerName: String = "Selected player",
    onTechnicalFoul: (Boolean) -> Unit = {},
    opponent: Boolean = true
) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (opponent) "Opponent Actions" else "Our team", style = MaterialTheme.typography.titleSmall)
            Row {
                ActionButton(if (opponent) "Opponent Foul" else "Personal Foul",
                    if (opponent) EventType.OPP_PF else EventType.PF,
                    onEvent, if (opponent) opponentEnabled else enabled, compact = true)
            }
            Row {
                ActionButton(if (opponent) "Opponent Turnover" else "Turnover",
                    if (opponent) EventType.OPP_TOV else EventType.TOV, onEvent,
                    if (opponent) opponentEnabled else enabled, compact = true)
            }
            Row {
                ActionButton(if (opponent) "Opponent Technical Foul" else "Technical foul",
                    onClick = { onTechnicalFoul(opponent) }, enabled = opponentEnabled, compact = true)
            }
            if (!opponent) Text("Selected player: $selectedPlayerName", style = MaterialTheme.typography.bodySmall)
        }
    }
}
