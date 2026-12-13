package com.example.basketballtracker.features.livegame.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.R
import com.example.basketballtracker.core.data.db.entities.PlayerEntity
import com.example.basketballtracker.features.livegame.domain.*
import com.example.basketballtracker.ui.theme.SportsColors
import com.example.basketballtracker.utils.formatClock
import com.example.basketballtracker.utils.periodLabel
import com.google.gson.Gson

private val eventEditSaver = Saver<SnapshotStateList<EventEdit>, String>(
    save = { Gson().toJson(it.toList()) },
    restore = { Gson().fromJson(it, Array<EventEdit>::class.java).toList().toMutableStateList() }
)

@Composable
fun EventEditDialog(
    events: List<LiveEvent>,
    players: List<PlayerEntity>,
    opponentName: String,
    quarterLengthSec: Int,
    enabled: Boolean,
    saving: Boolean,
    error: String?,
    onSave: (List<EventEdit>) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true
) {
    val drafts = rememberSaveable(events.map { it.id }, saver = eventEditSaver) { events.map { it.toEdit() }.toMutableStateList() }
    if (!visible) return
    val edits = runCatching {
        val assist = drafts.singleOrNull { !it.removed && it.type == EventType.AST }
        drafts.map { edit ->
            val normalized = if (edit.type in EventEdit.madeFieldGoals && drafts.any { it.type == EventType.AST })
                edit.copy(assistedByPlayerId = assist?.playerId) else edit
            normalized.also {
                if (!it.removed) {
                    it.validate(quarterLengthSec)
                    it.validateChangesFrom(events.first { original -> original.id == it.id }.toEdit())
                }
            }
        }
    }
    val changed = edits.getOrNull() != events.map { it.toEdit() }
    AlertDialog(
        modifier = Modifier.testTag("event-edit-dialog"),
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit event") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                drafts.forEachIndexed { index, edit ->
                    if (edit.type in setOf(EventType.JUMP_BALL, EventType.POSSESSION_AWARD)) {
                        Text("Awarded to: " + if (edit.possessionTeam == "team") "Our team" else opponentName)
                        Row {
                            TextButton(onClick = { drafts[index] = edit.copy(possessionTeam = "team") }, enabled = !saving) { Text("Our team") }
                            TextButton(onClick = { drafts[index] = edit.copy(possessionTeam = "opponent") }, enabled = !saving) { Text(opponentName) }
                        }
                    }
                    if (index > 0) HorizontalDivider()
                    Text(editTitle(edit.type), style = MaterialTheme.typography.titleSmall)
                    Text("${periodLabel(edit.period)} \u00b7 ${formatClock(edit.clockSecRemaining)}", style = MaterialTheme.typography.bodySmall)
                    val linkedAssist = edit.type == EventType.AST && drafts.any { it.type in EventEdit.madeFieldGoals }
                    val hasPlayer = !edit.type.isOpponentEvent() && edit.type !in setOf(EventType.PERIOD_START,
                        EventType.PERIOD_END, EventType.TECH_BENCH, EventType.TECH_COACH)
                    if (hasPlayer) {
                        val choices = (if (linkedAssist) listOf<Long?>(null) else emptyList()) + players.map { it.id }
                        PlayerEditChoice(playerLabel(edit.type), if (edit.removed) null else edit.playerId,
                            choices, players, enabled, optionalAssist = linkedAssist,
                            onSelect = { drafts[index] = edit.copy(playerId = it, removed = linkedAssist && it == null) })
                    } else if (edit.type.isOpponentEvent()) {
                        Text(opponentName, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (edit.type in EventEdit.fieldGoals) {
                        Text("Tap the court to change the shot location.", style = MaterialTheme.typography.bodySmall)
                        ShotLocationPicker(edit, enabled, onLocation = { x, y -> drafts[index] = edit.withShotLocation(x, y) })
                        val three = edit.type in setOf(EventType.THREE_MADE, EventType.THREE_MISS,
                            EventType.OPP_THREE_MADE, EventType.OPP_THREE_MISS)
                        Text("${if (three) 3 else 2}-point shot", style = MaterialTheme.typography.labelLarge)
                    }
                    if (edit.type in EventEdit.madeFieldGoals && drafts.none { it.type == EventType.AST }) {
                        PlayerEditChoice("Assisted by", edit.assistedByPlayerId,
                            listOf<Long?>(null) + players.filter { it.id != edit.playerId }.map { it.id }, players, enabled,
                            optionalAssist = true, onSelect = { drafts[index] = edit.copy(assistedByPlayerId = it) })
                    }
                    when (edit.turnoverCause) {
                        "STEAL" -> Text("Turnover caused by a steal", style = MaterialTheme.typography.bodySmall)
                        "OUT_OF_BOUNDS" -> Text("Out of bounds", style = MaterialTheme.typography.bodySmall)
                        "OTHER" -> Text("Other turnover", style = MaterialTheme.typography.bodySmall)
                    }
                }
                edits.exceptionOrNull()?.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDelete, enabled = enabled, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete event")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { edits.getOrNull()?.let(onSave) }, enabled = enabled && changed && edits.isSuccess) {
                Text(if (saving) "Saving..." else "Save changes")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") } }
    )
}

@Composable
private fun ShotLocationPicker(edit: EventEdit, enabled: Boolean, onLocation: (Float, Float) -> Unit) {
    val currentOnLocation by rememberUpdatedState(onLocation)
    val currentEnabled by rememberUpdatedState(enabled)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(15f / 14f)
            .testTag("edit-shot-court-${edit.id}")
            .pointerInput(Unit) {
                detectTapGestures { point ->
                    if (currentEnabled && size.width > 0 && size.height > 0) {
                        currentOnLocation((point.x / size.width * 15f).coerceIn(0f, 15f),
                            (point.y / size.height * 14f).coerceIn(0f, 14f))
                    }
                }
            }) {
            Image(painterResource(R.drawable.court_15x14_original_parquet), contentDescription = "Shot location court",
                modifier = Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            val shotColors = SportsColors
            Canvas(Modifier.matchParentSize()) {
                val x = edit.shotX
                val y = edit.shotY
                if (x != null && y != null) {
                    val center = Offset(x / 15f * size.width, y / 14f * size.height)
                    val made = edit.type in EventEdit.madeFieldGoals || edit.type in setOf(EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE)
                    val radius = 7.dp.toPx()
                    drawCircle(shotColors.Text, radius + 2.dp.toPx(), center)
                    if (made) drawCircle(shotColors.ShotMade, radius, center, style = Stroke(3.dp.toPx()))
                    else {
                        val d = radius * .7f
                        drawLine(shotColors.ShotMissed, center - Offset(d, d), center + Offset(d, d), 3.dp.toPx())
                        drawLine(shotColors.ShotMissed, center + Offset(-d, d), center + Offset(d, -d), 3.dp.toPx())
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerEditChoice(title: String, playerId: Long?, choices: List<Long?>, players: List<PlayerEntity>,
    enabled: Boolean, optionalAssist: Boolean = false, onSelect: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    fun name(id: Long?) = players.firstOrNull { it.id == id }?.let { "#${it.number} ${it.name}" }
        ?: if (optionalAssist) "No assist" else "Choose player"
    Column {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(name(playerId)) }
            DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                choices.forEach { id -> DropdownMenuItem(text = { Text(name(id)) }, onClick = { expanded = false; onSelect(id) }) }
            }
        }
    }
}

private fun playerLabel(type: EventType): String = when (type) {
    in EventEdit.fieldGoals, EventType.FT_MADE, EventType.FT_MISS -> "Shooter"
    EventType.BLK -> "Blocked by"
    EventType.REB_OFF, EventType.REB_DEF -> "Rebounded by"
    EventType.AST -> "Assisted by"
    EventType.STL -> "Stolen by"
    else -> "Player"
}

private fun editTitle(type: EventType): String = when (type) {
    in EventEdit.fieldGoals -> if (type in EventEdit.madeFieldGoals || type in setOf(EventType.OPP_TWO_MADE, EventType.OPP_THREE_MADE)) "Shot made" else "Shot missed"
    EventType.BLK, EventType.OPP_BLK -> "Block"
    EventType.REB_OFF, EventType.OPP_REB_O -> "Offensive rebound"
    EventType.REB_DEF, EventType.OPP_REB_D -> "Defensive rebound"
    EventType.AST, EventType.OPP_AST -> "Assist"
    EventType.FT_MADE, EventType.OPP_FT_MADE -> "Free throw made"
    EventType.FT_MISS, EventType.OPP_FT_MISS -> "Free throw missed"
    else -> formatEventPBP(type)
}
