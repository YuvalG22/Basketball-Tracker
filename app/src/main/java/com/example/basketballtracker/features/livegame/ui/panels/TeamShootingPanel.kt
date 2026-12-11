package com.example.basketballtracker.features.livegame.ui.panels

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.basketballtracker.features.livegame.domain.LiveEvent
import com.example.basketballtracker.features.livegame.domain.ShootingSplit
import com.example.basketballtracker.features.livegame.domain.computeTeamShooting
import com.example.basketballtracker.ui.theme.SportsColors

@Composable
fun TeamShootingPanel(events: List<LiveEvent>, opponentName: String, modifier: Modifier = Modifier) {
    val team = remember(events) { computeTeamShooting(events) }
    val opponent = remember(events) { computeTeamShooting(events, opponent = true) }
    Card(modifier.testTag("live-team-shooting"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text("Shooting", style = MaterialTheme.typography.titleSmall)
                Text("Made / attempts", fontSize = 10.sp, lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Afeka", modifier = Modifier.weight(1f), color = SportsColors.Green,
                    fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(32.dp))
                Text(opponentName, modifier = Modifier.weight(1f), color = Color(0xFF8185F5),
                    fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider()
            listOf(Triple("FG", team.fieldGoals, opponent.fieldGoals),
                Triple("2PT", team.twoPoint, opponent.twoPoint),
                Triple("3PT", team.threePoint, opponent.threePoint),
                Triple("FT", team.freeThrows, opponent.freeThrows)).forEach { (label, ours, theirs) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ShootingCell("Afeka", label, ours, Modifier.weight(1f))
                    Text(label, modifier = Modifier.width(32.dp), fontSize = 10.sp, lineHeight = 14.sp,
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ShootingCell(opponentName, label, theirs, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ShootingCell(name: String, label: String, split: ShootingSplit, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {
        contentDescription = "$name $label: ${split.made} made of ${split.attempts} attempts" +
            (split.percentage?.let { ", $it percent" } ?: ", no attempts")
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${split.made}/${split.attempts}", fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
        Text(split.percentage?.let { "$it%" } ?: "—", fontSize = 10.sp, lineHeight = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
