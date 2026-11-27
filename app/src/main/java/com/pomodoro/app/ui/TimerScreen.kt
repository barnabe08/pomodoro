package com.pomodoro.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Planner
import com.pomodoro.app.engine.Pomodoro
import com.pomodoro.app.engine.Snapshot
import com.pomodoro.app.engine.Timeline
import com.pomodoro.app.model.Phase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TimerScreen(modifier: Modifier, resumeTick: Int, onOpenPlanning: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val now = rememberNow()
    val run by Store.run.collectAsState()
    val sessions by Store.sessions.collectAsState()
    val settings by Store.settings.collectAsState()
    val blocked by Store.blocked.collectAsState()
    val snap = Timeline.snapshot(run, now)
    val allOk = remember(resumeTick) { Permissions.allGranted(context) }

    // Transition de phase pendant que l'écran est ouvert : on resynchronise (notif + alarmes).
    LaunchedEffect(snap.phase, snap.cycleIndex) { Pomodoro.refresh(context, announce = false) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Pomodoro", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))

        if (!allOk) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null)
                    Spacer(Modifier.width(12.dp))
                    Text("Autorisations manquantes : le blocage ou le démarrage automatique ne marchera pas. Touche ici pour régler.")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (blocked.isEmpty()) {
            AssistChip(onClick = {}, label = { Text("Aucune appli bloquée — choisis-les dans l'onglet Applis") },
                leadingIcon = { Icon(Icons.Filled.Info, null) })
            Spacer(Modifier.height(8.dp))
        }

        if (snap.phase == Phase.IDLE) {
            IdleContent(now, sessions, settings.workMinutes, settings.breakMinutes, onOpenPlanning)
        } else {
            ActiveContent(snap, now)
        }
    }
}

@Composable
private fun Dial(snap: Snapshot, now: Long) {
    val work = snap.phase == Phase.WORK
    val color = if (work) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progress = snap.progress(now)
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, -90f, 360f, false, style = s)
            drawArc(color, -90f, 360f * (1 - progress), false, style = s)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (work) "TRAVAIL" else "PAUSE", color = color, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text(formatClock(snap.remainingMs(now)), fontSize = 58.sp, fontWeight = FontWeight.Black)
            Text("Pomodoro ${snap.cycleIndex + 1} / ${snap.totalCycles}",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ActiveContent(snap: Snapshot, now: Long) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val work = snap.phase == Phase.WORK

    if (snap.title.isNotBlank()) Text(snap.title, style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(16.dp))
    Dial(snap, now)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(snap.totalCycles) { i ->
            val c = when {
                i < snap.cycleIndex -> MaterialTheme.colorScheme.primary
                i == snap.cycleIndex -> MaterialTheme.colorScheme.primary.copy(alpha = .5f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            Box(Modifier.size(12.dp).background(c, CircleShape))
        }
    }
    Spacer(Modifier.height(20.dp))

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (work) {
                Text("🔒 Applis bloquées · Maintenant", style = MaterialTheme.typography.labelLarge)
                Text(snap.task.ifBlank { "Pas de tâche prévue — concentre-toi sur l'essentiel." },
                    style = MaterialTheme.typography.titleMedium)
            } else {
                Text("🔓 Tout est débloqué · Respire, bouge, bois de l'eau", style = MaterialTheme.typography.labelLarge)
            }
            if (snap.nextTask.isNotBlank() || !work) {
                Spacer(Modifier.height(10.dp))
                Text("Ensuite", style = MaterialTheme.typography.labelLarge)
                Text(snap.nextTask.ifBlank { if (snap.cycleIndex + 1 >= snap.totalCycles) "Fin de la session 🎉" else "—" })
            }
        }
    }
    Spacer(Modifier.height(20.dp))

    val canStop = Pomodoro.canStop(now)
    OutlinedButton(onClick = { confirm = true }, enabled = canStop) {
        Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp))
        Text(if (canStop) "Arrêter la session" else "Mode strict : arrêt possible pendant la pause")
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Abandonner la session ?") },
        text = { Text("Les applis seront débloquées immédiatement.") },
        confirmButton = { TextButton({ confirm = false; Pomodoro.stop(context) }) { Text("Abandonner") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Continuer") } },
    )
}

@Composable
private fun IdleContent(
    now: Long, sessions: List<com.pomodoro.app.model.PlannedSession>,
    workMin: Int, breakMin: Int, onOpenPlanning: () -> Unit,
) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val next = remember(sessions, now / 60_000) {
        Planner.nextStart(sessions, now, zone, workMin * 60_000L, breakMin * 60_000L)
    }

    // Prochaine session automatique
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Prochaine session automatique", style = MaterialTheme.typography.labelLarge)
            if (next == null) {
                Text("Rien de planifié.", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onOpenPlanning) { Text("Remplir mon emploi du temps") }
            } else {
                val start = Instant.ofEpochMilli(next.startAt).atZone(zone)
                val day = when (start.toLocalDate()) {
                    LocalDate.now(zone) -> "Aujourd'hui"
                    LocalDate.now(zone).plusDays(1) -> "Demain"
                    else -> DAY_NAMES[start.dayOfWeek.value - 1]
                }
                Text("$day à ${Planner.formatMinutes(next.session.startMinutes)}",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(next.session.title.ifBlank { "Session" } + " · ${next.session.cycles} pomodoros")
                Text("Démarre dans ${formatDuration(next.startAt - now)}", style = MaterialTheme.typography.bodySmall)
                next.session.tasks.firstOrNull { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(6.dp)); Text("Première tâche : $it")
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))

    // Démarrage manuel
    var cycles by remember { mutableIntStateOf(4) }
    var goal by remember { mutableStateOf("") }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Lancer une session maintenant", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(goal, { goal = it }, label = { Text("Sur quoi tu bosses ?") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Stepper("Pomodoros", cycles, 1..12) { cycles = it }
            Text("Fin à ${endTime(now, cycles, workMin, breakMin)} · ${workMin} min travail / ${breakMin} min pause",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                Pomodoro.startManual(context, cycles, goal.ifBlank { "Session libre" }, List(cycles) { goal })
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Démarrer")
            }
        }
    }
    Spacer(Modifier.height(16.dp))

    // Planning du jour
    val today = LocalDate.now(zone).dayOfWeek.value
    val todays = Planner.forDay(sessions.filter { it.enabled }, today)
    Text("Aujourd'hui", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
    if (todays.isEmpty()) Text("Aucune session prévue aujourd'hui.", modifier = Modifier.fillMaxWidth())
    todays.forEach { s ->
        ListItem(
            headlineContent = { Text(s.title.ifBlank { "Session" }) },
            supportingContent = {
                Text(s.tasks.filter { it.isNotBlank() }.joinToString(" → ").ifBlank { "Pas de tâches renseignées" },
                    maxLines = 2)
            },
            leadingContent = {
                val end = s.startMinutes + s.cycles * (workMin + breakMin)
                Text("${Planner.formatMinutes(s.startMinutes)}\n${Planner.formatMinutes(end)}",
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            },
        )
    }
}

@Composable
fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton(onClick = { onChange((value - 1).coerceIn(range)) }, enabled = value > range.first) {
            Icon(Icons.Filled.Remove, "Moins")
        }
        Text("$value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.widthIn(min = 32.dp),
            textAlign = TextAlign.Center)
        IconButton(onClick = { onChange((value + 1).coerceIn(range)) }, enabled = value < range.last) {
            Icon(Icons.Filled.Add, "Plus")
        }
    }
}

private fun endTime(now: Long, cycles: Int, workMin: Int, breakMin: Int): String {
    val end = Instant.ofEpochMilli(now + cycles * (workMin + breakMin) * 60_000L).atZone(ZoneId.systemDefault())
    return "%02d:%02d".format(end.hour, end.minute)
}

fun formatDuration(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(0)
    val d = m / 1440; val h = (m % 1440) / 60; val mm = m % 60
    return when {
        d > 0 -> "${d} j ${h} h"
        h > 0 -> "${h} h ${mm} min"
        else -> "${mm + 1} min"
    }
}
