package com.pomodoro.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.pomodoro.app.engine.Pomodoro

class MainActivity : ComponentActivity() {
    /** Incrémenté à chaque retour dans l'appli, pour revérifier les autorisations. */
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PomodoroTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val tabs = listOf(
                    Triple("Minuteur", Icons.Filled.Timer, 0),
                    Triple("Planning", Icons.Filled.CalendarMonth, 1),
                    Triple("Applis", Icons.Filled.Block, 2),
                    Triple("Réglages", Icons.Filled.Settings, 3),
                )
                Scaffold(bottomBar = {
                    NavigationBar {
                        tabs.forEach { (label, icon, i) -> NavItem(label, icon, tab == i) { tab = i } }
                    }
                }) { pad ->
                    val m = Modifier.padding(pad)
                    when (tab) {
                        0 -> TimerScreen(m, resumeTick.intValue, onOpenPlanning = { tab = 1 }, onOpenSettings = { tab = 3 })
                        1 -> PlanningScreen(m)
                        2 -> AppsScreen(m)
                        else -> SettingsScreen(m, resumeTick.intValue)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        Pomodoro.refresh(this, announce = false)
    }
}

@Composable
private fun RowScope.NavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) =
    NavigationBarItem(selected = selected, onClick = onClick,
        icon = { Icon(icon, contentDescription = label) }, label = { Text(label) })
