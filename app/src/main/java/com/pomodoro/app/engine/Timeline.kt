package com.pomodoro.app.engine

import com.pomodoro.app.model.ActiveRun
import com.pomodoro.app.model.Phase

/** État instantané d'une session, calculé de façon purement déterministe à partir de l'heure. */
data class Snapshot(
    val phase: Phase,
    val cycleIndex: Int = 0,
    val totalCycles: Int = 0,
    val phaseStart: Long = 0,
    val phaseEnd: Long = 0,
    val task: String = "",
    val nextTask: String = "",
    val title: String = "",
) {
    val isBlocking: Boolean get() = phase == Phase.WORK
    fun remainingMs(now: Long): Long = (phaseEnd - now).coerceAtLeast(0)
    fun progress(now: Long): Float {
        val len = (phaseEnd - phaseStart).toFloat()
        return if (len <= 0f) 0f else ((now - phaseStart) / len).coerceIn(0f, 1f)
    }

    companion object {
        val IDLE = Snapshot(Phase.IDLE)
    }
}

object Timeline {
    fun snapshot(run: ActiveRun?, now: Long): Snapshot {
        if (run == null || run.cycles <= 0 || run.cycleMs <= 0) return Snapshot.IDLE
        if (now < run.startAt || now >= run.endAt) return Snapshot.IDLE
        val offset = now - run.startAt
        val index = (offset / run.cycleMs).toInt()
        val within = offset % run.cycleMs
        val cycleStart = run.startAt + index * run.cycleMs
        val working = within < run.workMs
        return Snapshot(
            phase = if (working) Phase.WORK else Phase.BREAK,
            cycleIndex = index,
            totalCycles = run.cycles,
            phaseStart = if (working) cycleStart else cycleStart + run.workMs,
            phaseEnd = if (working) cycleStart + run.workMs else cycleStart + run.cycleMs,
            task = run.taskFor(index),
            nextTask = if (index + 1 < run.cycles) run.taskFor(index + 1) else "",
            title = run.title,
        )
    }

    /** Prochain changement de phase strictement après [now], ou null si la session est finie. */
    fun nextBoundary(run: ActiveRun?, now: Long): Long? {
        if (run == null) return null
        if (now < run.startAt) return run.startAt
        val s = snapshot(run, now)
        return if (s.phase == Phase.IDLE) null else s.phaseEnd
    }
}
