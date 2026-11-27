package com.pomodoro.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Pomodoro
import com.pomodoro.app.engine.Timeline

@Composable
fun SettingsScreen(modifier: Modifier, resumeTick: Int) {
    val context = LocalContext.current
    val settings by Store.settings.collectAsState()
    val run by Store.run.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val acc = remember(resumeTick, tick) { Permissions.accessibilityEnabled(context) }
    val notif = remember(resumeTick, tick) { Permissions.notificationsGranted(context) }
    val alarms = remember(resumeTick, tick) { Permissions.exactAlarmsGranted(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val running = Timeline.snapshot(run, System.currentTimeMillis()).phase != com.pomodoro.app.model.Phase.IDLE

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Réglages", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))

        Text("Autorisations", style = MaterialTheme.typography.titleMedium)
        PermissionRow("Blocage des applis", "Service d'accessibilité « Pomodoro » : détecte l'appli ouverte pour la bloquer.",
            acc, "Activer") { Permissions.openAccessibility(context) }
        if (!acc && Build.VERSION.SDK_INT >= 33) {
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Option grisée ?", fontWeight = FontWeight.SemiBold)
                    Text("Android bloque l'accessibilité pour les applis installées hors Play Store. " +
                        "Ouvre la fiche de l'appli → menu ⋮ en haut à droite → « Autoriser les paramètres restreints », puis réessaie.",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton({ Permissions.openAppInfo(context) }) { Text("Ouvrir la fiche de l'appli") }
                }
            }
        }
        PermissionRow("Notifications", "Compte à rebours et alertes de début/fin de pause.", notif, "Autoriser") {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        PermissionRow("Alarmes exactes", "Pour que les sessions de l'emploi du temps démarrent pile à l'heure.",
            alarms, "Autoriser") { Permissions.openExactAlarms(context) }

        Spacer(Modifier.height(20.dp))
        Text("Durées", style = MaterialTheme.typography.titleMedium)
        if (running) Text("Les changements s'appliqueront à la prochaine session.", style = MaterialTheme.typography.bodySmall)
        Stepper("Travail (min)", settings.workMinutes, 5..90) {
            Store.setSettings(settings.copy(workMinutes = it)); Pomodoro.refresh(context, false)
        }
        Stepper("Pause (min)", settings.breakMinutes, 1..30) {
            Store.setSettings(settings.copy(breakMinutes = it)); Pomodoro.refresh(context, false)
        }
        TextButton(onClick = { Store.setSettings(settings.copy(workMinutes = 25, breakMinutes = 5)) }) {
            Text("Revenir au classique 25 / 5")
        }

        Spacer(Modifier.height(20.dp))
        Text("Discipline", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode strict")
                Text("Pendant le travail : impossible d'arrêter la session ou de débloquer une appli.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(settings.strictMode, { Store.setSettings(settings.copy(strictMode = it)) })
        }
    }
}

@Composable
private fun PermissionRow(title: String, desc: String, granted: Boolean, action: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = {
            Icon(if (granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
        },
        headlineContent = { Text(title) },
        supportingContent = { Text(desc) },
        trailingContent = { if (!granted) FilledTonalButton(onClick) { Text(action) } },
    )
}
