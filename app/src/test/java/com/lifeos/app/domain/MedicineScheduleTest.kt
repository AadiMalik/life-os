package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class MedicineScheduleTest {
    @Test fun parsesAndSortsTimes() {
        assertEquals(
            listOf(LocalTime.of(8, 0), LocalTime.of(14, 0), LocalTime.of(22, 0)),
            MedicineSchedule.parseTimes("22:00, 08:00,14:00, bad, 08:00"),
        )
    }

    @Test fun nextDoseLaterToday() {
        val times = MedicineSchedule.parseTimes("08:00,14:00")
        val now = LocalDateTime.of(2026, 12, 16, 9, 30)
        assertEquals(LocalDateTime.of(2026, 12, 16, 14, 0), MedicineSchedule.nextDose(times, now))
    }

    @Test fun nextDoseExactlyNowCounts() {
        val times = MedicineSchedule.parseTimes("14:00")
        val now = LocalDateTime.of(2026, 12, 16, 14, 0, 30)
        assertEquals(LocalDateTime.of(2026, 12, 16, 14, 0), MedicineSchedule.nextDose(times, now))
    }

    @Test fun nextDoseRollsToTomorrow() {
        val times = MedicineSchedule.parseTimes("08:00,14:00")
        val now = LocalDateTime.of(2026, 12, 31, 23, 0)
        assertEquals(LocalDateTime.of(2027, 1, 1, 8, 0), MedicineSchedule.nextDose(times, now))
    }

    @Test fun noTimesNoDose() {
        assertNull(MedicineSchedule.nextDose(emptyList(), LocalDateTime.now()))
    }

    @Test fun refillWarning() {
        assertEquals(4, MedicineSchedule.daysOfStockLeft(9, 2))
        assertFalse(MedicineSchedule.needsRefill(9, 2))
        assertTrue(MedicineSchedule.needsRefill(6, 2))
        assertFalse(MedicineSchedule.needsRefill(null, 2))
    }

    @Test fun formatsTwelveHour() {
        assertEquals("2:00 PM", MedicineSchedule.format(LocalTime.of(14, 0)))
        assertEquals("12:05 AM", MedicineSchedule.format(LocalTime.of(0, 5)))
        assertEquals("12:00 PM", MedicineSchedule.format(LocalTime.NOON))
    }

    @Test fun refillWarnsOnceWhenStockGetsLow() {
        // Two doses a day, warn at 3 whole days left = 7 tablets or fewer.
        assertEquals(null, MedicineSchedule.refillAlert(9, 8, 2))
        assertEquals(RefillAlert.Low, MedicineSchedule.refillAlert(8, 7, 2))
        assertEquals(null, MedicineSchedule.refillAlert(7, 6, 2))
        assertEquals(RefillAlert.Out, MedicineSchedule.refillAlert(1, 0, 2))
    }

    @Test fun noRefillAlertWithoutStockOrWhenStockGoesUp() {
        assertEquals(null, MedicineSchedule.refillAlert(null, null, 2))
        assertEquals(null, MedicineSchedule.refillAlert(5, 6, 2))
        assertEquals(null, MedicineSchedule.refillAlert(0, 0, 2))
    }
}
