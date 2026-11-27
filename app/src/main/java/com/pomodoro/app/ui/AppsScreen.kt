package com.pomodoro.app.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Timeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class AppEntry(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun AppsScreen(modifier: Modifier) {
    val context = LocalContext.current
    val blocked by Store.blocked.collectAsState()
    val settings by Store.settings.collectAsState()
    val run by Store.run.collectAsState()
    val now = rememberNow()
    // En mode strict, impossible de retirer une appli pendant le travail (sinon contournement trop facile).
    val locked = settings.strictMode && Timeline.snapshot(run, now).isBlocking
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val initiallyBlocked = Store.blocked.value
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != context.packageName }
                .map { ai ->
                    AppEntry(ai.packageName, pm.getApplicationLabel(ai).toString(),
                        runCatching { pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap() }.getOrNull())
                }
                .sortedWith(compareBy<AppEntry> { it.pkg !in initiallyBlocked }.thenBy { it.label.lowercase() })
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("Applis à bloquer", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Bloquées pendant les 25 min de travail, libres pendant la pause. ${blocked.size} sélectionnée(s).",
            style = MaterialTheme.typography.bodyMedium)
        if (locked) Text("🔒 Mode strict : modification impossible pendant le travail.",
            color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(query, { query = it }, leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text("Rechercher") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val shown = list.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.pkg }) { app ->
                    val checked = app.pkg in blocked
                    val toggle = {
                        if (!locked) Store.setBlocked(if (checked) blocked - app.pkg else blocked + app.pkg)
                    }
                    ListItem(
                        modifier = Modifier.clickable(enabled = !locked) { toggle() },
                        leadingContent = {
                            app.icon?.let { Image(it, null, Modifier.size(40.dp)) } ?: Spacer(Modifier.size(40.dp))
                        },
                        headlineContent = { Text(app.label) },
                        supportingContent = { Text(app.pkg, style = MaterialTheme.typography.bodySmall) },
                        trailingContent = { Checkbox(checked, { toggle() }, enabled = !locked) },
                    )
                }
            }
        }
    }
}
