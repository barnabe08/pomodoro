package com.pomodoro.app.engine

import com.pomodoro.app.model.PlannedSession
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PlannerTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val w = 25 * 60_000L
    private val b = 5 * 60_000L
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    // Vendredi 27 novembre 2026
    private val morning = PlannedSession(id = "a", title = "Matin", days = setOf(1, 2, 3, 4, 5), startMinutes = 9 * 60, cycles = 4)
    private val weekend = PlannedSession(id = "b", title = "WE", days = setOf(6), startMinutes = 14 * 60, cycles = 2)

    @Test fun nextIsLaterToday() {
        val o = Planner.nextStart(listOf(morning), at(2026, 11, 27, 8, 0), zone, w, b)!!
        assertEquals(at(2026, 11, 27, 9, 0), o.startAt)
    }

    @Test fun nextSkipsToSaturdayThenMonday() {
        val o = Planner.nextStart(listOf(morning, weekend), at(2026, 11, 27, 10, 0), zone, w, b)!!
        assertEquals("b", o.session.id); assertEquals(at(2026, 11, 28, 14, 0), o.startAt)
        val o2 = Planner.nextStart(listOf(morning), at(2026, 11, 27, 10, 0), zone, w, b)!!
        assertEquals(at(2026, 11, 30, 9, 0), o2.startAt)
    }

    @Test fun disabledIgnored() =
        assertNull(Planner.nextStart(listOf(morning.copy(enabled = false)), at(2026, 11, 27, 8, 0), zone, w, b))

    @Test fun ongoingCatchUp() {
        val o = Planner.ongoing(listOf(morning), at(2026, 11, 27, 10, 30), zone, w, b)!!
        assertEquals(at(2026, 11, 27, 9, 0), o.startAt)
        assertEquals(at(2026, 11, 27, 11, 0), o.endAt)
        assertNull(Planner.ongoing(listOf(morning), at(2026, 11, 27, 11, 0), zone, w, b))
    }

    @Test fun ongoingAcrossMidnight() {
        val late = PlannedSession(id = "c", days = setOf(5), startMinutes = 23 * 60 + 30, cycles = 2) // fin 00:30
        assertNotNull(Planner.ongoing(listOf(late), at(2026, 11, 28, 0, 15), zone, w, b))
    }
}
