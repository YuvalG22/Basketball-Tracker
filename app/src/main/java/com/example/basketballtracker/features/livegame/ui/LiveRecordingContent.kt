package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.*
import com.example.basketballtracker.features.livegame.ui.components.PlayerChoiceButton
import com.example.basketballtracker.features.livegame.ui.components.PickerActionButton
import com.example.basketballtracker.ui.theme.SportsColors
import com.example.basketballtracker.utils.formatClock

@Composable
fun LiveRecordingContent(vm: LiveGameViewModel, onEnd: () -> Unit) {
    val s by vm.ui.collectAsState()
    val pending by vm.pendingMadeShot.collectAsState()
    val rebound by vm.pendingRebound.collectAsState()
    val foulDrawn by vm.pendingFoulDrawn.collectAsState()
    val saving by vm.saving.collectAsState()
    val error by vm.error.collectAsState()
    val box = computeBoxByPlayer(s.events, vm.quarterLengthSec, s.clock.period, s.clock.secRemaining)
    val court = computeOnCourtIds(s.events)
    val players = s.players.associateBy { it.id }
    val selected = players[s.selectedPlayerId]
    val available = !saving && !s.isEnded && pending == null && rebound == null && foulDrawn == null
    val playerEnabled = available && selected != null && (box[selected.id]?.pf ?: 0) < 5
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var substitutes by rememberSaveable { mutableStateOf(false) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var outgoing by rememberSaveable { mutableStateOf<Long?>(null) }
    val record: (EventType, ShotMeta?) -> Unit = { type, meta ->
        if (available && (type.isOpponentEvent() || playerEnabled)) vm.addEvent(type, shotMeta = meta)
    }
    val roster: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Text("On court: ${court.size}/5", color = SportsColors.Green)
            PlayersPanel(gameDate = s.gameDateEpoch, onCourtPlayers = s.players.filter { it.id in court }, benchPlayers = s.players.filter { it.id !in court },
                selectedId = s.selectedPlayerId, box = box, events = s.events, clock = s.clock, quarterLengthSec = vm.quarterLengthSec, opponentName = s.opponentName,
                plusMinusById = s.plusMinusById, secondsPlayedById = s.secondsPlayedById,
                onSelect = { if (available) vm.selectPlayer(it) },
                onSubIn = { playerId ->
                    if (available && court.size < 5) vm.subIn(playerId)
                },
                onSubOut = { if (available) { outgoing = it; substitutes = true } }, modifier = Modifier.weight(1f))
        }
    }
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        ActionButtonsPanel(record, s.events.filter { it.type.isOpponentEvent() }, playerEnabled, modifier,
            opponentEnabled = available, selectedPlayerName = selected?.let { "#${it.number} ${it.name}" } ?: "Select a player")
    }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            val wide = maxWidth >= 840.dp
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wide) ScoreBoardPanel(s.gameDateEpoch, s.roundNumber, computeTeamScore(s.events), s.opponentName,
                    computeOppScore(s.events), s.isHomeGame, s.clock, vm::toggleClock, vm::nextQuarter, record,
                    available, s.isEnded, { if (available) onEnd() }, vm::adjustClock, vm::adjustPeriod,
                    computeTeamFoulsThisPeriod(s.events, s.gameId, s.clock.period),
                    computeOpponentFoulsThisPeriod(s.events, s.gameId, s.clock.period), Modifier.fillMaxWidth().heightIn(min = 88.dp))
                else Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Our team ${computeTeamScore(s.events)} - ${computeOppScore(s.events)} ${s.opponentName}",
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                    Text("Period ${s.clock.period} | ${formatClock(s.clock.secRemaining)} | ${if (s.clock.isRunning) "Running" else "Paused"}",
                        color = if (s.clock.isRunning) SportsColors.Green else MaterialTheme.colorScheme.onSurface)
                    ClockControls(s.clock, vm::toggleClock, vm::nextQuarter, available)
                    Row {
                        var end by remember { mutableStateOf(false) }
                        TextButton(onClick = { end = true }, enabled = available) { Text("End game") }
                        if (end) AlertDialog(onDismissRequest = { end = false }, title = { Text("End game?") },
                            confirmButton = { TextButton(onClick = { end = false; onEnd() }) { Text("End") } },
                            dismissButton = { TextButton(onClick = { end = false }) { Text("Cancel") } })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    roster(Modifier.weight(.3f).fillMaxHeight())
                    ActionsPanel(s.opponentName, s.isHomeGame, box, players, s.events, s.selectedPlayerId, record, { deletingId = it }, Modifier.weight(.4f).fillMaxHeight(), deletionEnabled = available)
                    buttons(Modifier.weight(.3f).fillMaxHeight().verticalScroll(rememberScrollState()))
                } else {
                    Text(selected?.let { "Selected: #${it.number} ${it.name}" } ?: "Choose a player in Roster")
                    TabRow(tab) { listOf("Record", "Roster", "Game Events").forEachIndexed { index, label ->
                        Tab(tab == index, onClick = { tab = index }, text = { Text(label) })
                    } }
                    when (tab) {
                        0 -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            PlayerGameStatsCard(box[s.selectedPlayerId], selected, record, emptyList())
                            buttons(Modifier.fillMaxWidth())
                        }
                        1 -> roster(Modifier.weight(1f))
                        else -> PlayByPlayPanel(s.opponentName, s.events, players, s.isHomeGame, { deletingId = it }, Modifier.weight(1f), deletionEnabled = available)
                    }
                }
            }
        }
        val deleting = s.events.firstOrNull { it.id == deletingId }
        LaunchedEffect(deletingId, deleting, saving) {
            if (deletingId != null && deleting == null && !saving) deletingId = null
        }
        deleting?.let { event ->
            val group = if (event.actionGroupId == null) listOf(event)
                else s.events.filter { it.actionGroupId == event.actionGroupId }
            AlertDialog(onDismissRequest = { if (!saving) deletingId = null },
                title = { Text("Delete event?") },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (group.size > 1) "These linked events will be deleted:" else "This event will be deleted:")
                    group.forEach { member ->
                        val name = if (member.type.isOpponentEvent()) s.opponentName
                            else players[member.playerId]?.let { "#${it.number} ${it.name}" } ?: "Team"
                        Text("$name: ${formatEventPBP(member.type)} | ${com.example.basketballtracker.utils.periodLabel(member.period)} ${formatClock(member.clockSecRemaining)}")
                    }
                    Text("Scores, statistics and lineup will update. The clock will stay unchanged.")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                } },
                confirmButton = { TextButton(onClick = { vm.deleteAction(event.id) }, enabled = available) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { deletingId = null }, enabled = !saving) { Text("Cancel") } })
        }
        pending?.let { shot -> AssistPickerDialog(s.players.filter { it.id in shot.eligibleIds },
            { vm.confirmMadeShot(null) }, vm::confirmMadeShot, vm::dismissAssistPicker, saving, error) }
        foulDrawn?.let { pendingFoul ->
            FoulDrawnPickerDialog(
                players = s.players.filter { it.id in pendingFoul.eligibleIds && it.id in court },
                onPlayerSelected = vm::confirmFoulDrawn,
                onClose = vm::dismissFoulDrawnPicker,
                saving = saving,
                error = error)
        }
        rebound?.let { pendingRebound ->
            ReboundPickerDialog(
                players = s.players.filter { it.id in pendingRebound.eligibleIds && it.id in court },
                opponentMiss = pendingRebound.opponentMiss,
                onPlayerRebound = vm::confirmRebound,
                onOpponentRebound = { vm.confirmRebound(null) },
                onOutOfBounds = { vm.dismissReboundPicker(outOfBounds = true) },
                onClose = { vm.dismissReboundPicker() },
                saving = saving,
                error = error)
        }
        if (substitutes) AlertDialog(onDismissRequest = { substitutes = false },
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            containerColor = SportsColors.Surface,
            titleContentColor = SportsColors.Text,
            textContentColor = SportsColors.Text,
            title = { Text(if (outgoing == null && court.size == 5) "Choose outgoing player" else "Choose incoming player",
                fontSize = 24.sp, fontWeight = FontWeight.Bold) },
            text = { Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (outgoing == null && court.size == 5) s.players.filter { it.id in court }.forEach { p ->
                    PlayerChoiceButton(p, onClick = { outgoing = p.id }, enabled = available)
                } else {
                    if (outgoing != null) PickerActionButton("Remove player (play short)",
                        onClick = { vm.subOut(outgoing!!); substitutes = false }, enabled = available, color = SportsColors.Orange)
                    val eligible = s.players.filter { it.id !in court && (box[it.id]?.pf ?: 0) < 5 }
                    if (eligible.isEmpty()) Text("No eligible bench players")
                    eligible.forEach { p -> PlayerChoiceButton(p, onClick = { vm.substitute(outgoing, p.id); substitutes = false },
                        enabled = available, prefix = "Add ") }
                }
            } }, confirmButton = {}, dismissButton = { TextButton(onClick = { substitutes = false }) {
                Text("Cancel", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = SportsColors.Muted)
            } })
    }
}
