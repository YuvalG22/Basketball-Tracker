package com.example.basketballtracker.features.livegame.ui.panels

import com.example.basketballtracker.ui.theme.SportsColors
import android.R.attr.alpha
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontFamily.Companion.Monospace
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.toUpperCase
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.basketballtracker.features.livegame.domain.EventType
import com.example.basketballtracker.features.livegame.domain.GameClock
import com.example.basketballtracker.features.livegame.domain.ShotMeta
import com.example.basketballtracker.features.livegame.ui.components.ActionButton
import com.example.basketballtracker.features.livegame.ui.components.FoulDots
import com.example.basketballtracker.features.livegame.ui.components.ClockToggleButton
import com.example.basketballtracker.features.livegame.ui.components.NextPeriodButton
import com.example.basketballtracker.ui.theme.inter
import com.example.basketballtracker.utils.formatClock
import com.example.basketballtracker.utils.periodLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Locale.getDefault
import androidx.compose.ui.platform.LocalLocale

@Composable
fun ScoreBoardPanel(
    gameDateEpoch: Long,
    roundNumber: Int,
    teamScore: Int,
    opponentName: String,
    opponentScore: Int,
    isHomeGame: Boolean,
    clock: GameClock,
    onToggleClock: () -> Unit,
    onNextQuarter: () -> Unit,
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean,
    isEnded: Boolean,
    onEndGame: () -> Unit,
    adjustClock: (Int) -> Unit,
    onAdjustPeriod: (Int) -> Unit,
    homeFouls: Int,
    awayFouls: Int,
    modifier: Modifier,
    hasError: Boolean = false,
    possession: String? = null,
    onFlipPossession: () -> Unit = {},
    onStats: () -> Unit,
) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline),
    ) {
        ScoreBoard(
            clock = clock,
            teamScore = teamScore,
            opponentName = opponentName,
            opponentScore = opponentScore,
            isHomeGame = isHomeGame,
            adjustClock = adjustClock,
            onAdjustPeriod = onAdjustPeriod,
            homeFouls = homeFouls,
            awayFouls = awayFouls,
            possession = possession,
            scoreAccessory = { PossessionArrow(possession, onFlipPossession, enabled && !isEnded) },
            centerContent = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                            CloudStatusIcon(hasError)
                        }
                        ScoreBoardClock(clock, adjustClock, onAdjustPeriod)
                        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                            ScoreBoardMenu(onEndGame, onStats, enabled && !isEnded)
                        }
                    }
                    if (clock.secRemaining <= 0 && !clock.isRunning && !isEnded) {
                        NextPeriodButton(
                            onClick = onNextQuarter,
                            enabled = enabled,
                            modifier = Modifier.width(144.dp),
                        )
                    } else {
                        ClockToggleButton(
                            isRunning = clock.isRunning,
                            onClick = onToggleClock,
                            enabled = enabled && !isEnded && clock.secRemaining > 0,
                            modifier = Modifier.width(144.dp),
                        )
                    }
                }
            },
        )
    }
}

@Composable
fun CloudStatusIcon(hasError: Boolean) {
    Icon(
        imageVector = if (hasError) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDone,
        contentDescription = if (hasError) "Error present" else "No errors",
        tint = if (hasError) MaterialTheme.colorScheme.error else SportsColors.Green,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
fun ScoreBoardMenu(onEndGame: () -> Unit, onStats: () -> Unit, endGameEnabled: Boolean = true) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    Box() {
        IconButton(onClick = { menuExpanded = true }) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Scoreboard menu"
            )
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(4.dp),
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
        ) {
            DropdownMenuItem(
                text = { Text("Stats") },
                onClick = {
                    menuExpanded = false
                    onStats()
                },
            )
            DropdownMenuItem(
                enabled = endGameEnabled,
                text = {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("End Game", color = MaterialTheme.colorScheme.error)
                    }
                },
                onClick = {
                    menuExpanded = false
                    showEndDialog = true
                },
            )

        }
    }
    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("End game?") },
            text = { Text("Are you sure you want to end the game? You won’t be able to continue recording events.") },
            confirmButton = {
                Button(
                    onClick = {
                        showEndDialog = false
                        onEndGame()
                    }
                ) { Text("End") }
            },
            dismissButton = {
                TextButton(onClick = { showEndDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun LeftAnimatedScore(score: Int) {
    AnimatedContent(
        targetState = score,
        transitionSpec = {
            slideInVertically { height -> height } + fadeIn() togetherWith
                    slideOutVertically { height -> -height } + fadeOut()
        }
    ) { target ->
        Text(
            text = target.toString(),
            style = MaterialTheme.typography.displayLarge,
            fontSize = 64.sp,
            lineHeight = 72.sp,
            textAlign = TextAlign.End,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun RightAnimatedScore(score: Int) {
    AnimatedContent(
        targetState = score,
        transitionSpec = {
            slideInVertically { height -> height } + fadeIn() togetherWith
                    slideOutVertically { height -> -height } + fadeOut()
        }
    ) { target ->
        Text(
            text = target.toString(),
            style = MaterialTheme.typography.displayLarge,
            fontSize = 64.sp,
            lineHeight = 72.sp,
            textAlign = TextAlign.Start,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun ScoreBoard(
    clock: GameClock,
    teamScore: Int,
    opponentName: String,
    opponentScore: Int,
    isHomeGame: Boolean,
    adjustClock: (Int) -> Unit,
    onAdjustPeriod: (Int) -> Unit,
    homeFouls: Int,
    awayFouls: Int,
    centerContent: (@Composable () -> Unit)? = null,
    scoreAccessory: (@Composable () -> Unit)? = null,
    possession: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 112.dp)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.width(10.dp).fillMaxHeight().background(SportsColors.Team)
        )
        LeftTeamScore(
            "AFEKA",
            teamScore,
            fouls = homeFouls,
            label = if (isHomeGame) "HOME" else "AWAY",
            scoreAccessory = if (possession != "opponent") scoreAccessory else null,
        )
        if (centerContent != null) {
            centerContent()
        } else {
            ScoreBoardClock(
                clock = clock,
                adjustClock = adjustClock,
                onAdjustPeriod = onAdjustPeriod,
            )
        }
        RightTeamScore(
            opponentName.uppercase(LocalLocale.current.platformLocale),
            opponentScore,
            fouls = awayFouls,
            label = if (isHomeGame) "AWAY" else "HOME",
            scoreAccessory = if (possession == "opponent") scoreAccessory else null,
        )
        Box(
            Modifier.width(10.dp).fillMaxHeight().background(SportsColors.Opponent)
        )
    }
}

@Composable
fun ScoreBoardClock(
    clock: GameClock,
    adjustClock: (Int) -> Unit,
    onAdjustPeriod: (Int) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable { showDialog = true }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            formatClock(clock.secRemaining),
            modifier = Modifier.width(120.dp),
            style = MaterialTheme.typography.headlineMedium,
            fontSize = 36.sp,
            lineHeight = 42.sp,
            fontFamily = Monospace,
            fontWeight = FontWeight.ExtraBold,
            color = if (!clock.isRunning && clock.secRemaining < 600) {
                MaterialTheme.colorScheme.error
            } else if (clock.isRunning) {
                SportsColors.Green
            } else {
                SportsColors.Text
            },
            textAlign = TextAlign.Center,
        )

        Text(
            "${periodLabel(clock.period)} | ${if (clock.isRunning) "Running" else "Paused"}",
            style = MaterialTheme.typography.titleSmall,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
            color = SportsColors.Muted,
        )
    }

    if (showDialog) {
        ClockAdjustDialog(
            clock = clock,
            onDismiss = { showDialog = false },
            onAdjustClock = adjustClock,
            onAdjustPeriod = onAdjustPeriod
        )
    }
}

@Composable
fun ClockControls(
    clock: GameClock,
    onToggleClock: () -> Unit,
    onNextQuarter: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (clock.secRemaining <= 0 && !clock.isRunning) {
            NextPeriodButton(onNextQuarter, enabled, Modifier.weight(1f))
        } else {
            ClockToggleButton(
                clock.isRunning, onToggleClock,
                enabled && clock.secRemaining > 0, Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun RowScope.RightTeamScore(name: String, score: Int, fouls: Int, label: String,
    scoreAccessory: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.widthIn(min = 128.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End) {
            scoreAccessory?.invoke()
            RightAnimatedScore(score)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontFamily = inter,
                fontWeight = FontWeight.Black,
                color = SportsColors.Muted,
            )
            Text(
                name,
                style = MaterialTheme.typography.titleLarge,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontFamily = inter,
                fontWeight = FontWeight.Black,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            FoulDots(fouls = fouls)
        }
    }
}

@Composable
fun RowScope.LeftTeamScore(name: String, score: Int, fouls: Int, label: String,
    scoreAccessory: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontFamily = inter,
                fontWeight = FontWeight.Black,
                color = SportsColors.Muted,
            )
            Text(
                name,
                style = MaterialTheme.typography.titleLarge,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontFamily = inter,
                fontWeight = FontWeight.Black,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            FoulDots(
                fouls = fouls,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(Modifier.widthIn(min = 128.dp), verticalAlignment = Alignment.CenterVertically) {
            LeftAnimatedScore(score)
            scoreAccessory?.invoke()
        }
    }
}

@Composable
fun RowScope.OppScoreButton(
    label: String,
    type: EventType,
    onEvent: (EventType, ShotMeta?) -> Unit,
    enabled: Boolean
) {
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onEvent(type, null)
        },
        enabled = enabled,
        modifier = Modifier
            .weight(1f)
            .height(30.dp)
            .padding(0.dp),
        shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
    ) {
        Text(
            text = label,
            color = if (enabled) SportsColors.Text else SportsColors.Muted,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ClockAdjustDialog(
    clock: GameClock,
    onDismiss: () -> Unit,
    onAdjustClock: (Int) -> Unit,
    onAdjustPeriod: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SportsColors.Surface,
        title = {
            Text(
                text = "Adjust Game Clock",
                color = SportsColors.Text,
                fontWeight = FontWeight.Black
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Q${clock.period} • ${formatClock(clock.secRemaining)}",
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    color = SportsColors.Text
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClockAdjustRow(
                        label = "10 sec",
                        onMinus = { onAdjustClock(-10) },
                        onPlus = { onAdjustClock(10) }
                    )

                    ClockAdjustRow(
                        label = "30 sec",
                        onMinus = { onAdjustClock(-30) },
                        onPlus = { onAdjustClock(30) }
                    )

                    ClockAdjustRow(
                        label = "1 min",
                        onMinus = { onAdjustClock(-60) },
                        onPlus = { onAdjustClock(60) }
                    )
                }

                HorizontalDivider(
                    Modifier,
                    DividerDefaults.Thickness,
                    color = SportsColors.Text.copy(alpha = 0.1f)
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Period correction",
                        color = SportsColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )

                    ClockAdjustRow(
                        label = "Quarter",
                        onMinus = { onAdjustPeriod(-1) },
                        onPlus = { onAdjustPeriod(1) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "DONE",
                    color = SportsColors.Accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun ClockAdjustRow(
    label: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            modifier = Modifier.weight(1f),
            onClick = onMinus,
            colors = ButtonDefaults.buttonColors(
                containerColor = SportsColors.Raised,
                contentColor = SportsColors.Text
            ),
            shape = RoundedCornerShape(4.dp)
        ) {
            Text("- $label", fontWeight = FontWeight.Bold)
        }

        Button(
            modifier = Modifier.weight(1f),
            onClick = onPlus,
            colors = ButtonDefaults.buttonColors(
                containerColor = SportsColors.Accent,
                contentColor = SportsColors.OnAccent
            ),
            shape = RoundedCornerShape(4.dp)
        ) {
            Text("+ $label", fontWeight = FontWeight.Black)
        }
    }
}

@Composable
fun PossessionArrow(possession: String?, onFlip: () -> Unit, enabled: Boolean) {
    val teamPointsLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    TextButton(onClick = onFlip, enabled = enabled && possession != null,
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFFFD600))) {
        Text(if (possession == null) "—" else if ((possession == "team") == teamPointsLeft) "◀" else "▶",
            fontSize = 26.sp, modifier = Modifier.semantics {
                contentDescription = "Possession: " + (possession ?: "unknown") + "; tap to flip"
            })
    }
}
