package com.pomodoro.app.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pomodoro.app.data.Store

/** Reçoit les alarmes (changement de phase, début de session planifiée) et le redémarrage du téléphone. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        when (intent.action) {
            Pomodoro.ACTION_PLANNED -> {
                val id = intent.getStringExtra(Pomodoro.EXTRA_PLANNED_ID)
                val session = Store.sessions.value.firstOrNull { it.id == id && it.enabled }
                val busy = Store.run.value?.let { System.currentTimeMillis() < it.endAt } == true
                if (session != null && !busy) {
                    Pomodoro.startPlanned(context, session, System.currentTimeMillis())
                    return
                }
                Pomodoro.refresh(context, announce = false)
            }
            Pomodoro.ACTION_PHASE -> Pomodoro.refresh(context, announce = true)
            else -> Pomodoro.refresh(context, announce = false) // BOOT_COMPLETED, changement d'heure…
        }
    }
}
