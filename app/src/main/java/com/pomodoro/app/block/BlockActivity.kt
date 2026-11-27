package com.pomodoro.app.block

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Timeline
import com.pomodoro.app.ui.PomodoroTheme
import com.pomodoro.app.ui.formatClock
import com.pomodoro.app.ui.rememberNow

/** Écran plein qui recouvre une appli bloquée pendant la phase de travail. */
class BlockActivity : ComponentActivity() {
    companion object { const val EXTRA_PKG = "pkg" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val appName = intent.getStringExtra(EXTRA_PKG)?.let { pkg ->
            runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }
                .getOrDefault(pkg)
        } ?: "Cette appli"

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })

        setContent {
            PomodoroTheme {
                val now = rememberNow()
                val run by Store.run.collectAsState()
                val snap = Timeline.snapshot(run, now)
                // Fin de la phase de travail : on libère l'utilisateur.
                LaunchedEffect(snap.isBlocking) { if (!snap.isBlocking) finish() }

                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val on = MaterialTheme.colorScheme.onPrimary
                    Text("🍅", fontSize = 64.sp)
                    Spacer(Modifier.height(16.dp))
                    Text("$appName est bloquée", color = on, fontSize = 22.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("Pause dans", color = on.copy(alpha = .8f))
                    Text(formatClock(snap.remainingMs(now)), color = on, fontSize = 56.sp, fontWeight = FontWeight.Black)
                    if (snap.task.isNotBlank()) {
                        Spacer(Modifier.height(24.dp))
                        Text("Ta tâche maintenant", color = on.copy(alpha = .8f))
                        Text(snap.task, color = on, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(40.dp))
                    Button(onClick = { goHome() }, colors = ButtonDefaults.buttonColors(
                        containerColor = on, contentColor = MaterialTheme.colorScheme.primary)) {
                        Text("OK, je m'y remets")
                    }
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
