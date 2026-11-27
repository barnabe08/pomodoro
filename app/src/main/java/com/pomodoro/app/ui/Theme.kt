package com.pomodoro.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

val Tomato = Color(0xFFE5483B)
val TomatoDark = Color(0xFFFF6E5E)
val Leaf = Color(0xFF2E9E5B)
val LeafDark = Color(0xFF5BD08A)

private val Light = lightColorScheme(
    primary = Tomato, onPrimary = Color.White,
    secondary = Leaf, onSecondary = Color.White,
    primaryContainer = Color(0xFFFFDAD5), onPrimaryContainer = Color(0xFF410001),
    secondaryContainer = Color(0xFFC9F0D6), onSecondaryContainer = Color(0xFF00210E),
    background = Color(0xFFFFFBFA), surface = Color(0xFFFFFBFA),
)
private val Dark = darkColorScheme(
    primary = TomatoDark, onPrimary = Color(0xFF3B0905),
    secondary = LeafDark, onSecondary = Color(0xFF00391B),
    primaryContainer = Color(0xFF7A1F17), onPrimaryContainer = Color(0xFFFFDAD5),
    secondaryContainer = Color(0xFF115230), onSecondaryContainer = Color(0xFFC9F0D6),
)

@Composable
fun PomodoroTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/** Heure courante, rafraîchie chaque seconde (pour les comptes à rebours). */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - now % 1000)
        }
    }
    return now
}

fun formatClock(ms: Long): String {
    val total = (ms + 999) / 1000
    return "%02d:%02d".format(total / 60, total % 60)
}

val DAY_SHORT = listOf("L", "M", "M", "J", "V", "S", "D")
val DAY_NAMES = listOf("Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")
