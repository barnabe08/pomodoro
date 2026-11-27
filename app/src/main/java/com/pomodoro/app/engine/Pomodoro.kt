package com.pomodoro.app.engine

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pomodoro.app.R
import com.pomodoro.app.data.Store
import com.pomodoro.app.model.ActiveRun
import com.pomodoro.app.model.Phase
import com.pomodoro.app.model.PlannedSession
import com.pomodoro.app.ui.MainActivity
import java.time.ZoneId

/**
 * Chef d'orchestre : démarre/arrête les sessions, programme les alarmes
 * (prochain changement de phase + prochaine session de l'emploi du temps) et met à jour la notification.
 */
object Pomodoro {
    const val ACTION_PHASE = "com.pomodoro.app.PHASE"
    const val ACTION_PLANNED = "com.pomodoro.app.PLANNED"
    const val EXTRA_PLANNED_ID = "planned_id"

    private const val CH_ONGOING = "ongoing"
    private const val CH_ALERTS = "alerts"
    private const val NOTIF_ONGOING = 1
    private const val NOTIF_ALERT = 2

    private fun workMs() = Store.settings.value.workMinutes * 60_000L
    private fun breakMs() = Store.settings.value.breakMinutes * 60_000L

    fun startManual(context: Context, cycles: Int, title: String, tasks: List<String>) {
        start(context, ActiveRun(System.currentTimeMillis(), cycles, workMs(), breakMs(), title, tasks))
    }

    fun startPlanned(context: Context, session: PlannedSession, startAt: Long) {
        start(
            context,
            ActiveRun(startAt, session.cycles, workMs(), breakMs(),
                session.title.ifBlank { "Session planifiée" }, session.tasks, session.id),
        )
    }

    private fun start(context: Context, run: ActiveRun) {
        Store.setRun(run)
        refresh(context, announce = true)
    }

    fun stop(context: Context) {
        Store.setRun(null)
        NotificationManagerCompat.from(context).cancel(NOTIF_ONGOING)
        refresh(context, announce = false)
    }

    /** Session courante autorisée à être arrêtée ? (mode strict : pas pendant le travail) */
    fun canStop(now: Long = System.currentTimeMillis()): Boolean =
        !Store.settings.value.strictMode || Timeline.snapshot(Store.run.value, now).phase != Phase.WORK

    /**
     * Point d'entrée unique, appelé à chaque alarme, au démarrage du téléphone, à l'ouverture
     * de l'appli et à chaque modification du planning. Idempotent.
     */
    fun refresh(context: Context, announce: Boolean) {
        Store.init(context)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        var run = Store.run.value

        // Session terminée → on nettoie.
        if (run != null && now >= run.endAt) {
            Store.setRun(null); run = null
            NotificationManagerCompat.from(context).cancel(NOTIF_ONGOING)
            if (announce) alert(context, "Session terminée 🎉", "Bravo, tous les pomodoros sont faits.")
        }

        // Rattrapage : une session planifiée devrait être en cours mais rien ne tourne (alarme ratée, redémarrage…).
        if (run == null) {
            val occ = Planner.ongoing(Store.sessions.value, now, zone, workMs(), breakMs())
            if (occ != null) {
                val caught = ActiveRun(occ.startAt, occ.session.cycles, workMs(), breakMs(),
                    occ.session.title.ifBlank { "Session planifiée" }, occ.session.tasks, occ.session.id)
                Store.setRun(caught)
                run = caught
            }
        }

        val snap = Timeline.snapshot(run, now)
        if (snap.phase != Phase.IDLE) {
            showOngoing(context, snap)
            if (announce) {
                if (snap.phase == Phase.WORK) alert(context,
                    "Au travail — pomodoro ${snap.cycleIndex + 1}/${snap.totalCycles}",
                    snap.task.ifBlank { "Concentration : tes applis sont bloquées." })
                else alert(context, "Pause ☕ ${Store.settings.value.breakMinutes} min",
                    "Tout est débloqué." + if (snap.nextTask.isNotBlank()) " Ensuite : ${snap.nextTask}" else "")
            }
        }

        // Alarme du prochain changement de phase.
        schedule(context, ACTION_PHASE, 10, Timeline.nextBoundary(run, now))
        // Alarme de la prochaine session du planning.
        val next = Planner.nextStart(Store.sessions.value, now, zone, workMs(), breakMs())
        schedule(context, ACTION_PLANNED, 20, next?.startAt, next?.session?.id)
    }

    private fun schedule(context: Context, action: String, rc: Int, at: Long?, plannedId: String? = null) {
        val am = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, AlarmReceiver::class.java).setAction(action)
        if (plannedId != null) intent.putExtra(EXTRA_PLANNED_ID, plannedId)
        val pi = PendingIntent.getBroadcast(context, rc, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) { am.cancel(pi); return }
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            // setAlarmClock : la plus fiable, ignore le mode Doze.
            val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE)
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    // --- Notifications ------------------------------------------------------------------------

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_ONGOING, "Minuteur en cours",
            NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "Début / fin de phase",
            NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
    }

    private fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    private fun openApp(context: Context) = PendingIntent.getActivity(context, 1,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE)

    private fun showOngoing(context: Context, snap: Snapshot) {
        if (!canNotify(context)) return
        val work = snap.phase == Phase.WORK
        val n = NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(if (work) "🍅 Travail ${snap.cycleIndex + 1}/${snap.totalCycles}" else "☕ Pause")
            .setContentText(if (work) snap.task.ifBlank { snap.title } else
                (if (snap.nextTask.isNotBlank()) "Ensuite : ${snap.nextTask}" else "Profite, tout est débloqué"))
            // Compte à rebours natif : pas besoin de service qui tourne en permanence.
            .setWhen(snap.phaseEnd).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ONGOING, n) }
    }

    private fun alert(context: Context, title: String, text: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true).setTimeoutAfter(60_000)
            .setContentIntent(openApp(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ALERT, n) }
    }
}
