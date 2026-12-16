package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class DoseAlarmPlanTest {
    private val now = LocalDateTime.of(2026, 12, 16, 9, 0)

    @Test fun laterTimesRingTodayEarlierTimesTomorrow() {
        val slots = DoseAlarmPlan.upcoming(listOf(1L to "08:00,20:00"), now, emptySet())
        assertEquals(listOf(now.withHour(20), now.withHour(8).plusDays(1)), slots.map { it.at })
    }

    @Test fun aDoseDueRightNowIsNotRungAgain() {
        val slots = DoseAlarmPlan.upcoming(listOf(1L to "09:00"), now, emptySet())
        assertEquals(now.plusDays(1), slots.single().at)
    }

    @Test fun takenEarlyMovesToTomorrow() {
        val slots = DoseAlarmPlan.upcoming(listOf(1L to "20:00"), now, setOf(1L to "20:00"))
        assertEquals(now.withHour(20).plusDays(1), slots.single().at)
    }

    @Test fun lateNightRollsOverToTheNextDay() {
        val late = LocalDateTime.of(2026, 12, 31, 23, 30)
        val slot = DoseAlarmPlan.upcoming(listOf(2L to "08:00"), late, emptySet()).single()
        assertEquals(LocalDateTime.of(2027, 1, 1, 8, 0), slot.at)
    }

    @Test fun requestCodesAreUniquePerMedicineAndTime() {
        val codes = (1L..50L).flatMap { id -> listOf(0, 1, 719, 1439).map { DoseAlarmPlan.requestCode(id, LocalTime.MIN.plusMinutes(it.toLong())) } }
        assertEquals(codes.size, codes.toSet().size)
        assertTrue(codes.all { it >= 0 })
        val c = DoseAlarmPlan.requestCode(999_999, LocalTime.of(23, 59))
        assertTrue(c > 0)
        assertNotEquals(c, DoseAlarmPlan.snoozeCode(c))
        assertTrue(DoseAlarmPlan.snoozeCode(0) < 0)
        val lowestSnooze = DoseAlarmPlan.snoozeCode(DoseAlarmPlan.requestCode(999_999, LocalTime.of(23, 59)))
        assertTrue(DoseAlarmPlan.refillCode(1) < lowestSnooze)
        assertTrue(DoseAlarmPlan.refillCode(499_999_999) < lowestSnooze)
    }
}
