package com.pomodoro.app.engine

import com.pomodoro.app.model.PlannedSession
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Calculs sur l'emploi du temps (sans dépendance Android, donc testables). */
object Planner {

    data class Occurrence(val session: PlannedSession, val startAt: Long, val endAt: Long)

    fun durationMs(session: PlannedSession, workMs: Long, breakMs: Long): Long =
        session.cycles * (workMs + breakMs)

    private fun startOn(session: PlannedSession, date: LocalDate, zone: ZoneId): Long =
        ZonedDateTime.of(date.atStartOfDay(), zone)
            .plusMinutes(session.startMinutes.toLong())
            .toInstant().toEpochMilli()

    /** Prochain démarrage (strictement après [now]) parmi les sessions actives. */
    fun nextStart(
        sessions: List<PlannedSession>, now: Long, zone: ZoneId,
        workMs: Long, breakMs: Long,
    ): Occurrence? {
        val today = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone).toLocalDate()
        var best: Occurrence? = null
        for (s in sessions) {
            if (!s.enabled || s.days.isEmpty() || s.cycles <= 0) continue
            for (d in 0..7) {
                val date = today.plusDays(d.toLong())
                if (date.dayOfWeek.value !in s.days) continue
                val start = startOn(s, date, zone)
                if (start <= now) continue
                if (best == null || start < best.startAt) {
                    best = Occurrence(s, start, start + durationMs(s, workMs, breakMs))
                }
                break
            }
        }
        return best
    }

    /**
     * Session planifiée qui devrait être en cours à [now] (utile après un redémarrage
     * ou si l'alarme a été ratée). On regarde aussi la veille pour les sessions qui passent minuit.
     */
    fun ongoing(
        sessions: List<PlannedSession>, now: Long, zone: ZoneId,
        workMs: Long, breakMs: Long,
    ): Occurrence? {
        val today = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone).toLocalDate()
        for (s in sessions) {
            if (!s.enabled || s.cycles <= 0) continue
            for (d in listOf(0L, 1L)) {
                val date = today.minusDays(d)
                if (date.dayOfWeek.value !in s.days) continue
                val start = startOn(s, date, zone)
                val end = start + durationMs(s, workMs, breakMs)
                if (now in start until end) return Occurrence(s, start, end)
            }
        }
        return null
    }

    /** Sessions d'un jour donné, triées par heure. */
    fun forDay(sessions: List<PlannedSession>, dayOfWeek: Int): List<PlannedSession> =
        sessions.filter { dayOfWeek in it.days }.sortedBy { it.startMinutes }

    fun formatMinutes(m: Int): String {
        val mm = ((m % 1440) + 1440) % 1440
        return "%02d:%02d".format(mm / 60, mm % 60)
    }
}
