package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogProperties
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.features.livegame.ui.panels.*
import com.example.basketballtracker.features.livegame.ui.components.PlayerChoiceGrid
import com.example.basketballtracker.features.livegame.ui.components.PickerActionButton
import com.example.basketballtracker.ui.theme.SportsColors
import com.example.basketballtracker.utils.formatClock

@Composable
fun LiveRecordingContent(vm: LiveGameViewModel, onEnd: () -> Unit) {
    val s by vm.ui.collectAsState()
    val pending by vm.pendingMadeShot.collectAsState()
    val rebound by vm.pendingRebound.collectAsState()
    val foulDrawn by vm.pendingFoulDrawn.collectAsState()
    val foulFlow by vm.pendingFoulFlow.collectAsState()
    val turnover by vm.pendingTurnover.collectAsState()
    val saving by vm.saving.collectAsState()
    val pendingSaves by vm.pendingSaveCount.collectAsState()
    val saveFailed by vm.saveFailed.collectAsState()
    val error by vm.error.collectAsState()
    val box = remember(s.events, s.clock.period, s.clock.secRemaining) {
        computeBoxByPlayer(s.events, vm.quarterLengthSec, s.clock.period, s.clock.secRemaining,
            s.secondsPlayedById, s.plusMinusById)
    }
    val court = remember(s.events) { computeOnCourtIds(s.events) }
    val players = s.players.associateBy { it.id }
    val selected = players[s.selectedPlayerId]
    val available =
        !saving && !s.isEnded && pending == null && rebound == null && foulDrawn == null && foulFlow == null && turnover == null
    LaunchedEffect(s.needsJumpBall, s.needsLegacyPossession, saving) {
        if (!saving && (s.needsJumpBall || s.needsLegacyPossession)) vm.setClockRunning(false)
    }
    val playerEnabled = available && selected != null && (box[selected.id]?.pf ?: 0) < 5
    var outOfBounds by rememberSaveable { mutableStateOf(false) }
    var legacyWinner by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var substitutes by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var outgoing by rememberSaveable { mutableStateOf<Long?>(null) }
    val record: (EventType, ShotMeta?) -> Unit = { type, meta ->
        if (available && (type.isOpponentEvent() || playerEnabled)) vm.addEvent(
            type,
            shotMeta = meta
        )
    }
    val roster: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Text("On court: ${court.size}/5", color = SportsColors.Green)
            PlayersPanel(
                gameDate = s.gameDateEpoch,
                onCourtPlayers = s.players.filter { it.id in court },
                benchPlayers = s.players.filter { it.id !in court },
                selectedId = s.selectedPlayerId,
                box = box,
                events = s.events,
                clock = s.clock,
                quarterLengthSec = vm.quarterLengthSec,
                opponentName = s.opponentName,
                plusMinusById = s.plusMinusById,
                secondsPlayedById = s.secondsPlayedById,
                onSelect = { if (available) vm.selectPlayer(it) },
                onSubIn = { playerId ->
                    if (available && court.size < 5) vm.subIn(playerId)
                },
                onSubOut = {
                    if (available) {
                        outgoing = it; substitutes = true
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
    val buttons: @Composable (Modifier, Boolean) -> Unit = { modifier, opponent ->
        ActionButtonsPanel(
            record,
            playerEnabled,
            modifier,
            opponentEnabled = available,
            selectedPlayerName = selected?.let { "#${it.number} ${it.name}" } ?: "Select a player",
            onTechnicalFoul = vm::startTechnicalFoul,
            opponent = opponent)
    }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)) {
            val wide = maxWidth >= 1100.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (wide) ScoreBoardPanel(
                    s.gameDateEpoch,
                    s.roundNumber,
                    computeTeamScore(s.events),
                    s.opponentName,
                    computeOppScore(s.events),
                    s.isHomeGame,
                    s.clock,
                    vm::toggleClock,
                    vm::nextQuarter,
                    record,
                    available,
                    s.isEnded,
                    { if (available) onEnd() },
                    vm::adjustClock,
                    vm::adjustPeriod,
                    computeTeamFoulsThisPeriod(s.events, s.gameId, s.clock.period),
                    computeOpponentFoulsThisPeriod(s.events, s.gameId, s.clock.period),
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 112.dp),
                    hasError = error != null,
                    possession = s.possession,
                    onFlipPossession = vm::flipPossession,
                )
                else Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (s.possession != "opponent") {
                            PossessionArrow(s.possession, vm::flipPossession, available)
                        }
                        Text(
                            "Our team ${computeTeamScore(s.events)} - ${computeOppScore(s.events)} ${s.opponentName}",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (s.possession == "opponent") {
                            PossessionArrow(s.possession, vm::flipPossession, available)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Period ${s.clock.period} | ${formatClock(s.clock.secRemaining)} | ${if (s.clock.isRunning) "Running" else "Paused"}",
                            color = if (s.clock.isRunning) SportsColors.Green else MaterialTheme.colorScheme.onSurface,
                        )
                        CloudStatusIcon(hasError = error != null)
                    }
                    ClockControls(s.clock, vm::toggleClock, vm::nextQuarter, available)
                    Row {
                        var end by remember { mutableStateOf(false) }
                        TextButton(
                            onClick = { end = true },
                            enabled = available
                        ) { Text("End game") }
                        if (end) AlertDialog(
                            onDismissRequest = { end = false },
                            title = { Text("End game?") },
                            confirmButton = {
                                TextButton(onClick = { end = false; onEnd() }) {
                                    Text(
                                        "End"
                                    )
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    end = false
                                }) { Text("Cancel") }
                            })
                    }
                }
                if (wide) BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().testTag("live-body")
                ) {
                    val centerWidth = (maxWidth - 560.dp - 16.dp).coerceAtLeast(0.dp)
                    val actionsHeight = minOf(270.dp, maxHeight * .55f)
                    val courtHeight = minOf(
                        (centerWidth - 24.dp).coerceAtLeast(0.dp) / (28f / 15f) + 24.dp,
                        (maxHeight - actionsHeight - 8.dp).coerceAtLeast(0.dp)
                    )
                    val courtTop = ((maxHeight - courtHeight - actionsHeight - 8.dp) / 2)
                        .coerceAtLeast(0.dp)
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.width(280.dp).padding(top = courtTop)) {
                            roster(Modifier
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .testTag("live-roster"))
                        }
                        Box(Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            ) {
                            Column(
                                Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(
                                    8.dp,
                                    Alignment.CenterVertically
                                )
                            ) {
                                FullCourtPanel(
                                    s.opponentName, s.events, record, playerEnabled, available,
                                    Modifier
                                        .fillMaxWidth()
                                        .height(courtHeight)
                                        
                                )
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(actionsHeight),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    buttons(Modifier.width(160.dp).fillMaxHeight()
                                        .verticalScroll(rememberScrollState()), false)
                                    TeamShootingPanel(s.events, s.opponentName,
                                        Modifier.weight(1f).fillMaxHeight()
                                            .verticalScroll(rememberScrollState()))
                                    buttons(Modifier.width(160.dp).fillMaxHeight()
                                        .verticalScroll(rememberScrollState()), true)
                                }
                            }
                        }
                        Box(
                            Modifier.width(280.dp).padding(top = courtTop)
                        ) {
                            PlayByPlayPanel(
                                s.opponentName, s.events, players, s.isHomeGame, { editingId = it },
                                Modifier.fillMaxWidth().fillMaxHeight()
                                    .testTag("live-game-info"),
                                editingEnabled = available && pendingSaves == 0 && s.events.all { it.id > 0 }
                            )
                        }
                    }
                } else {
                    Text(selected?.let { "Selected: #${it.number} ${it.name}" }
                        ?: "Choose a player in Roster")
                    TabRow(tab) {
                        listOf("Record", "Roster", "Game Events").forEachIndexed { index, label ->
                            Tab(tab == index, onClick = { tab = index }, text = { Text(label) })
                        }
                    }
                    when (tab) {
                        0 -> Column(Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())) {
                            FullCourtPanel(
                                s.opponentName,
                                s.events,
                                record,
                                playerEnabled,
                                available,
                                Modifier,
                            )
                            TeamShootingPanel(s.events, s.opponentName,
                                Modifier.fillMaxWidth().padding(vertical = 8.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopStart) {
                                    buttons(Modifier
                                        .widthIn(max = 160.dp)
                                        .fillMaxWidth(), false)
                                }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopEnd) {
                                    buttons(Modifier
                                        .widthIn(max = 160.dp)
                                        .fillMaxWidth(), true)
                                }
                            }
                        }

                        1 -> roster(Modifier.weight(1f))
                        else -> PlayByPlayPanel(
                            s.opponentName,
                            s.events,
                            players,
                            s.isHomeGame,
                            { editingId = it },
                            Modifier.weight(1f),
                            editingEnabled = available && pendingSaves == 0 && s.events.all { it.id > 0 }
                        )
                    }
                }
            }
        }
        val editing = s.events.firstOrNull { it.id == editingId }
        LaunchedEffect(editingId, editing, saving) {
            if (editingId != null && editing == null && !saving) {
                editingId = null; deletingId = null
            }
        }
        editing?.let { event ->
            val group = if (event.actionGroupId == null) listOf(event)
            else s.events.filter { it.actionGroupId == event.actionGroupId }
            key(event.id) {
                EventEditDialog(
                    group,
                    s.players,
                    s.opponentName,
                    vm.quarterLengthSec,
                    available,
                    saving,
                    error,
                    onSave = vm::editAction,
                    onDelete = { deletingId = event.id },
                    onDismiss = { editingId = null },
                    visible = deletingId == null
                )
            }
        }
        val deleting = s.events.firstOrNull { it.id == deletingId }
        LaunchedEffect(deletingId, deleting, saving) {
            if (deletingId != null && deleting == null && !saving) deletingId = null
        }
        deleting?.let { event ->
            val group = if (event.actionGroupId == null) listOf(event)
            else s.events.filter { it.actionGroupId == event.actionGroupId }
            AlertDialog(
                onDismissRequest = { if (!saving) deletingId = null },
                title = { Text("Delete event?") },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(if (group.size > 1) "These linked events will be deleted:" else "This event will be deleted:")
                        group.forEach { member ->
                            val name = if (member.type.isOpponentEvent()) s.opponentName
                            else players[member.playerId]?.let { "#${it.number} ${it.name}" }
                                ?: "Team"
                            Text(
                                "$name: ${formatEventPBP(member.type)} | ${
                                    com.example.basketballtracker.utils.periodLabel(
                                        member.period
                                    )
                                } ${formatClock(member.clockSecRemaining)}"
                            )
                        }
                        Text("Scores, statistics and lineup will update. The clock will stay unchanged.")
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { vm.deleteAction(event.id) },
                        enabled = available
                    ) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { deletingId = null },
                        enabled = !saving
                    ) { Text("Cancel") }
                })
        }
        pending?.let { shot ->
            AssistPickerDialog(
                s.players.filter { it.id in shot.eligibleIds },
                { vm.confirmMadeShot(null) },
                vm::confirmMadeShot,
                vm::dismissAssistPicker,
                saving,
                error,
                onOpponentAssist = if (shot.type.isOpponentEvent()) vm::confirmOpponentMadeShot else null
            )
        }
        foulFlow?.let { flow ->
            FoulFlowDialog(
                flow,
                s.players.filter { it.id in court },
                box,
                s.opponentName,
                vm::chooseFoulKind,
                vm::chooseFoulDrawn,
                vm::chooseFreeThrowCount,
                vm::chooseFreeThrowShooter,
                { made -> vm.recordFreeThrow(made, flow.completed) },
                vm::changeFreeThrowShooter,
                vm::chooseTechnicalRecipient,
                vm::cancelFoulFlow,
                saving,
                error,
                onOffensiveFoul = vm::chooseOffensiveFoul,
                roster = s.players
            )
        }
        foulDrawn?.let { pendingFoul ->
            FoulDrawnPickerDialog(
                players = s.players.filter { it.id in pendingFoul.eligibleIds && it.id in court },
                onPlayerSelected = vm::confirmFoulDrawn,
                onClose = vm::dismissFoulDrawnPicker,
                saving = saving,
                error = error
            )
        }
        turnover?.let { pendingTurnover ->
            key(pendingTurnover.choosingStealer) {
                TurnoverPickerDialog(
                    pendingTurnover,
                    s.players.filter { it.id in pendingTurnover.eligibleIds && it.id in court },
                    vm::chooseTurnoverCause, vm::confirmSteal, vm::backToTurnoverCause,
                    vm::cancelTurnover, saving, error
                )
            }
        }
        rebound?.let { pendingRebound ->
            key(pendingRebound.choosingBlocker, pendingRebound.blockAvailable) {
                ReboundPickerDialog(
                    players = s.players.filter { it.id in pendingRebound.eligibleIds && it.id in court },
                    opponentMiss = pendingRebound.opponentMiss,
                    onPlayerRebound = {
                        if (pendingRebound.choosingBlocker) vm.confirmBlock(it) else vm.confirmRebound(
                            it
                        )
                    },
                    onOpponentRebound = { vm.confirmRebound(null) },
                    onOutOfBounds = { vm.pauseForOutOfBounds(); outOfBounds = true },
                    onClose = { if (pendingRebound.choosingBlocker) vm.cancelBlockChoice() else vm.dismissReboundPicker() },
                    saving = saving,
                    error = error,
                    choosingBlocker = pendingRebound.choosingBlocker,
                    onBlock = if (pendingRebound.blockAvailable) ({ vm.startBlockChoice() }) else null
                )
            }
        }
        if (outOfBounds && rebound != null) AlertDialog(
            onDismissRequest = { if (!saving) outOfBounds = false },
            title = { Text("Out of bounds — whose ball?") },
            confirmButton = { TextButton(onClick = { vm.awardOutOfBounds("team"); outOfBounds = false }, enabled = !saving) { Text("Our ball") } },
            dismissButton = { TextButton(onClick = { vm.awardOutOfBounds("opponent"); outOfBounds = false }, enabled = !saving) { Text("Opponent ball") } }
        )
        if (!saving && (s.needsJumpBall || s.needsLegacyPossession)) AlertDialog(
            onDismissRequest = {},
            title = { Text(if (s.needsLegacyPossession && legacyWinner != null) "Who has possession now?" else "Who won the jump ball?") },
            text = { Text(if (s.needsLegacyPossession) "Initialize possession for this existing game."
                else "Selecting the winner starts the game clock.") },
            confirmButton = { TextButton(onClick = {
                if (s.needsLegacyPossession && legacyWinner == null) legacyWinner = "team"
                else { vm.chooseJumpBall(legacyWinner ?: "team", if (s.needsLegacyPossession) "team" else null); legacyWinner = null }
            }) { Text("Our team") } },
            dismissButton = { TextButton(onClick = {
                if (s.needsLegacyPossession && legacyWinner == null) legacyWinner = "opponent"
                else { vm.chooseJumpBall(legacyWinner ?: "opponent", if (s.needsLegacyPossession) "opponent" else null); legacyWinner = null }
            }) { Text(s.opponentName.ifBlank { "Opponent" }) } }
        )
        if (substitutes) AlertDialog(
            onDismissRequest = { substitutes = false },
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            containerColor = SportsColors.Surface,
            titleContentColor = SportsColors.Text,
            textContentColor = SportsColors.Text,
            title = {
                Text(
                    if (outgoing == null && court.size == 5) "Choose outgoing player" else "Choose incoming player",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (outgoing == null && court.size == 5) {
                        PlayerChoiceGrid(s.players.filter { it.id in court },
                            { outgoing = it }, enabled = available)
                    } else {
                        if (outgoing != null) PickerActionButton(
                            "Remove player (play short)",
                            onClick = { vm.subOut(outgoing!!); substitutes = false },
                            enabled = available,
                            color = SportsColors.Orange, compact = true
                        )
                        val eligible =
                            s.players.filter { it.id !in court && (box[it.id]?.pf ?: 0) < 5 }
                        if (eligible.isEmpty()) Text("No eligible bench players")
                        PlayerChoiceGrid(eligible,
                            { vm.substitute(outgoing, it); substitutes = false },
                            enabled = available)
                    }
                }
            }, confirmButton = {}, dismissButton = {
                TextButton(onClick = { substitutes = false }) {
                    Text(
                        "Cancel",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SportsColors.Muted
                    )
                }
            })
    }
    if (saveFailed) AlertDialog(
        onDismissRequest = {},
        title = { Text("Actions haven't saved yet") },
        text = { Text("$pendingSaves actions are waiting to save on this device. Keep the app open and retry. Your actions will save in order.") },
        confirmButton = { TextButton(onClick = vm::retrySaving) { Text("Retry saving") } }
    )

}
