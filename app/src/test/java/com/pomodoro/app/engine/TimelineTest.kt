package com.pomodoro.app.engine

import com.pomodoro.app.model.ActiveRun
import com.pomodoro.app.model.Phase
import org.junit.Assert.*
import org.junit.Test

class TimelineTest {
    private val min = 60_000L
    private val run = ActiveRun(startAt = 1_000_000L, cycles = 3, workMs = 25 * min, breakMs = 5 * min,
        title = "Révisions", tasks = listOf("Maths", "", "Anglais"))

    @Test fun beforeStartIsIdle() = assertEquals(Phase.IDLE, Timeline.snapshot(run, run.startAt - 1).phase)

    @Test fun firstWorkPhase() {
        val s = Timeline.snapshot(run, run.startAt + 10 * min)
        assertEquals(Phase.WORK, s.phase); assertTrue(s.isBlocking)
        assertEquals(0, s.cycleIndex); assertEquals("Maths", s.task)
        assertEquals(15 * min, s.remainingMs(run.startAt + 10 * min))
    }

    @Test fun breakUnblocks() {
        val s = Timeline.snapshot(run, run.startAt + 25 * min)
        assertEquals(Phase.BREAK, s.phase); assertFalse(s.isBlocking)
        assertEquals(run.startAt + 30 * min, s.phaseEnd)
    }

    @Test fun secondCycleAndNextTask() {
        val s = Timeline.snapshot(run, run.startAt + 31 * min)
        assertEquals(1, s.cycleIndex); assertEquals("", s.task); assertEquals("Anglais", s.nextTask)
    }

    @Test fun endsAfterLastBreak() {
        assertEquals(Phase.BREAK, Timeline.snapshot(run, run.endAt - 1).phase)
        assertEquals(Phase.IDLE, Timeline.snapshot(run, run.endAt).phase)
        assertNull(Timeline.nextBoundary(run, run.endAt))
    }

    @Test fun boundaries() {
        assertEquals(run.startAt, Timeline.nextBoundary(run, 0))
        assertEquals(run.startAt + 25 * min, Timeline.nextBoundary(run, run.startAt))
        assertEquals(run.startAt + 30 * min, Timeline.nextBoundary(run, run.startAt + 25 * min))
    }
}
