package com.example.basketballtracker.features.players.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.basketballtracker.core.data.db.entities.*
import com.example.basketballtracker.features.players.data.PlayersRepository
import kotlinx.coroutines.launch

@Composable
fun SeasonTeamEditor(players: List<PlayerEntity>, season: String, repo: PlayersRepository, onDismiss: () -> Unit) {
    var selected by rememberSaveable(season) { mutableStateOf(players.filter { it.belongsTo(season) }.map { it.id }) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Team for $season") },
        text = { Column {
            Text("Select who belongs to this season. Past games and statistics are kept.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(players, key = { it.id }) { player ->
                    Row(Modifier.fillMaxWidth()) {
                        Checkbox(checked = player.id in selected, enabled = !saving, onCheckedChange = { checked ->
                            selected = if (checked) selected + player.id else selected - player.id
                        })
                        Text(player.name + " #" + player.number, Modifier.padding(top = 12.dp))
                    }
                }
            }
        } },
        confirmButton = { TextButton(enabled = !saving, onClick = {
            saving = true
            scope.launch {
                try { repo.saveTeam(season, selected.toSet()); onDismiss() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { error = "Could not save the team. Try again." }
                finally { saving = false }
            }
        }) { Text(if (saving) "Saving…" else "Save team") } },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
}
