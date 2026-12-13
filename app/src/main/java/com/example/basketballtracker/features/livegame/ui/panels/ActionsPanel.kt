package com.example.basketballtracker.features.livegame.ui.panels

import com.example.basketballtracker.ui.theme.SportsColors
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.R
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.domain.PlayerBox
import com.example.basketballtracker.features.livegame.domain.formatMinutes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.collections.get

fun isThreePointShot(x: Float, y: Float): Boolean =
    com.example.basketballtracker.features.livegame.domain.isThreePointLocation(x, y)

data class ShotUi(
    val x: Float,
    val y: Float,
    val made: Boolean,
    val isThree: Boolean
)

@Composable
fun StatColumn(
    title: String,
    value: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = title,
            color = SportsColors.Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun PlayerGameSummaryCard(
    playerBox: PlayerBox?,
    player: PlayerEntity?,
    secondsPlayed: Int,
    plusMinus: Int,
    opponentName: String,
    gameDate: Long,
    shots: List<ShotUi> = emptyList()
) {
    val playerName = player?.name ?: ""
    val playerNumber = player?.number ?: ""
    val pts = playerBox?.pts ?: 0
    val ast = playerBox?.ast ?: 0
    val reb = playerBox?.rebTotal ?: 0
    val stl = playerBox?.stl ?: 0
    val blk = playerBox?.blk ?: 0
    val tov = playerBox?.tov ?: 0
    val pf = playerBox?.pf ?: 0
    val fgm = playerBox?.fgm ?: 0
    val fga = playerBox?.fga ?: 0
    val fgpct = playerBox?.fgPct ?: 0
    val threem = playerBox?.threem ?: 0
    val threea = playerBox?.threea ?: 0
    val threePct = playerBox?.threePct ?: 0
    val ftm = playerBox?.ftm ?: 0
    val fta = playerBox?.fta ?: 0
    val ftPct = playerBox?.ftPct ?: 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SportsColors.Raised),
    ) {
        if (player == null) return@Card
        Row(
            modifier = Modifier.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "#${playerNumber}",
                style = MaterialTheme.typography.titleSmall,
                color = SportsColors.Muted,
            )
            Text(
                playerName,
                style = MaterialTheme.typography.titleSmall,
                color = SportsColors.Text,
            )
        }
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 1.dp,
            color = SportsColors.Text.copy(alpha = 0.08f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "vs $opponentName",
                style = MaterialTheme.typography.titleSmall,
                color = SportsColors.Muted,
            )
            val date = SimpleDateFormat("E, MMM d, yyyy", Locale.ENGLISH)
                .format(Date(gameDate))
            Text(
                text = date,
                style = MaterialTheme.typography.bodySmall,
                color = SportsColors.Muted,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SportsColors.Raised),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                title = "MIN",
                value = formatMinutes(secondsPlayed),
            )
            StatColumn(
                title = "PTS",
                value = pts.toString(),
            )
            StatColumn(
                title = "AST",
                value = ast.toString(),
            )
            StatColumn(
                title = "REB",
                value = reb.toString(),
            )
            StatColumn(
                title = "STL",
                value = stl.toString(),
            )
            StatColumn(
                title = "BLK",
                value = blk.toString(),
            )
        }
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 1.dp,
            color = SportsColors.Text.copy(alpha = 0.08f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                title = "TO",
                value = tov.toString(),
            )
            StatColumn(
                title = "PF",
                value = pf.toString(),
            )
            StatColumn(
                title = "FD",
                value = (playerBox?.foulsDrawn ?: 0).toString(),
            )
            StatColumn(
                title = "PIR",
                value = (playerBox?.pir ?: 0).toString(),
            )
            StatColumn(
                title = "+/-",
                value = if (plusMinus > 0) "+$plusMinus" else "$plusMinus",
            )
        }
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 1.dp,
            color = SportsColors.Text.copy(alpha = 0.08f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                title = "FG (${fgpct}%)",
                value = "${fgm}/${fga}",
            )
            StatColumn(
                title = "3PT (${threePct}%)",
                value = "${threem}/${threea}",
            )
            StatColumn(
                title = "FT (${ftPct}%)",
                value = "${ftm}/${fta}",
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    PlayerShotChart(
        shots = shots
    )
}

@Composable
fun PlayerShotChart(
    shots: List<ShotUi> = emptyList()
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(15f / 14f)
            .clip(RoundedCornerShape(4.dp))
            .background(SportsColors.Raised),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxSize()
        ) {
            Image(
                painter = painterResource(R.drawable.half_court),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds
            )

            val shotColors = SportsColors
            Canvas(modifier = Modifier.matchParentSize()) {
                shots.forEach { shot ->
                    val center = Offset(
                        x = (shot.x / 15f) * size.width,
                        y = (shot.y / 14f) * size.height
                    )

                    if (shot.made) {
                        drawCircle(
                            color = shotColors.ShotMade,
                            radius = 7f,
                            center = center
                        )
                        drawCircle(
                            color = shotColors.Text,
                            radius = 7f,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                    } else {
                        drawCircle(
                            color = shotColors.ShotMissed,
                            radius = 7f,
                            center = center
                        )
                        drawCircle(
                            color = shotColors.Text,
                            radius = 7f,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                    }
                }
            }
        }
    }
}
