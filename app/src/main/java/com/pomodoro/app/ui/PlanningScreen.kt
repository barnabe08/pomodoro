package com.pomodoro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Planner
import com.pomodoro.app.engine.Pomodoro
import com.pomodoro.app.model.PlannedSession

@Composable
fun PlanningScreen(modifier: Modifier) {
    val context = LocalContext.current
    val sessions by Store.sessions.collectAsState()
    val settings by Store.settings.collectAsState()
    var editing by remember { mutableStateOf<PlannedSession?>(null) }

    editing?.let { s ->
        SessionEditor(modifier, s, settings.workMinutes, settings.breakMinutes,
            isNew = sessions.none { it.id == s.id },
            onSave = { Store.upsertSession(it); Pomodoro.refresh(context, false); editing = null },
            onDelete = { Store.deleteSession(s.id); Pomodoro.refresh(context, false); editing = null },
            onCancel = { editing = null })
        return
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp)) {
            item {
                Text("Emploi du temps", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Les sessions démarrent toutes seules à l'heure prévue. Note à l'avance ce que tu feras à chaque pomodoro.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }
            if (sessions.isEmpty()) item {
                Text("Aucune session. Appuie sur + pour en créer une.", Modifier.padding(vertical = 24.dp))
            }
            for (day in 1..7) {
                val list = Planner.forDay(sessions, day)
                if (list.isEmpty()) continue
                item(key = "h$day") {
                    Text(DAY_NAMES[day - 1], style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                }
                items(list, key = { "$day-${it.id}" }) { s ->
                    val end = s.startMinutes + s.cycles * (settings.workMinutes + settings.breakMinutes)
                    ListItem(
                        modifier = Modifier.fillMaxWidth().clickable { editing = s },
                        headlineContent = { Text(s.title.ifBlank { "Session" }) },
                        overlineContent = {
                            Text("${Planner.formatMinutes(s.startMinutes)} – ${Planner.formatMinutes(end)} · ${s.cycles} 🍅")
                        },
                        supportingContent = {
                            val t = s.tasks.take(s.cycles).filter { it.isNotBlank() }
                            Text(if (t.isEmpty()) "Pas de tâches renseignées" else t.joinToString(" → "), maxLines = 2)
                        },
                        trailingContent = {
                            Switch(s.enabled, { Store.upsertSession(s.copy(enabled = it)); Pomodoro.refresh(context, false) })
                        },
                    )
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { editing = PlannedSession() },
            icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Session") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SessionEditor(
    modifier: Modifier, initial: PlannedSession, workMin: Int, breakMin: Int, isNew: Boolean,
    onSave: (PlannedSession) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    var title by remember { mutableStateOf(initial.title) }
    var days by remember { mutableStateOf(initial.days) }
    var start by remember { mutableIntStateOf(initial.startMinutes) }
    var cycles by remember { mutableIntStateOf(initial.cycles) }
    val tasks = remember { mutableStateListOf<String>().apply { addAll(initial.tasks); while (size < 12) add("") } }
    var pickTime by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Annuler") }
            Text(if (isNew) "Nouvelle session" else "Modifier la session",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (!isNew) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Supprimer") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(title, { title = it }, label = { Text("Nom (ex. Révisions, Projet…)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(16.dp))
        Text("Jours", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in 1..7) FilterChip(selected = d in days,
                onClick = { days = if (d in days) days - d else days + d },
                label = { Text(DAY_SHORT[d - 1]) })
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Début", Modifier.weight(1f))
            OutlinedButton(onClick = { pickTime = true }) {
                Icon(Icons.Filled.Schedule, null); Spacer(Modifier.width(6.dp)); Text(Planner.formatMinutes(start))
            }
        }
        Stepper("Pomodoros", cycles, 1..12) { cycles = it }
        val end = start + cycles * (workMin + breakMin)
        Text("Fin à ${Planner.formatMinutes(end)} (${cycles * (workMin + breakMin)} min)",
            style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(16.dp))
        Text("Programme de la session", style = MaterialTheme.typography.titleMedium)
        Text("Ce que tu feras pendant chaque pomodoro (affiché sur l'écran de blocage).",
            style = MaterialTheme.typography.bodySmall)
        for (i in 0 until cycles) {
            val from = start + i * (workMin + breakMin)
            OutlinedTextField(
                value = tasks[i], onValueChange = { tasks[i] = it },
                label = { Text("🍅 ${i + 1} · ${Planner.formatMinutes(from)}–${Planner.formatMinutes(from + workMin)}") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                onSave(initial.copy(title = title.trim(), days = days, startMinutes = start, cycles = cycles,
                    tasks = tasks.take(cycles).map { it.trim() }))
            },
            enabled = days.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
        ) { Text("Enregistrer") }
        if (days.isEmpty()) Text("Choisis au moins un jour.", color = MaterialTheme.colorScheme.error)
    }

    if (pickTime) {
        val state = rememberTimePickerState(start / 60, start % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton({ start = state.hour * 60 + state.minute; pickTime = false }) { Text("OK") } },
            dismissButton = { TextButton({ pickTime = false }) { Text("Annuler") } },
            text = { TimePicker(state) },
        )
    }
}
