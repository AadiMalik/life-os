package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class CaregiverAlertTest {
    private val day = LocalDate.of(2026, 12, 17)
    private val eight = LocalTime.of(8, 0)

    @Test fun checksAnHourAfterTheDose() {
        assertEquals(day.atTime(9, 0), CaregiverAlert.checkAt(day, eight, day.atTime(8, 0)))
        // A snoozed or late alarm keeps the same check time.
        assertEquals(day.atTime(9, 0), CaregiverAlert.checkAt(day, eight, day.atTime(8, 20)))
        assertEquals(day.atTime(9, 31), CaregiverAlert.checkAt(day, eight, day.atTime(9, 30)))
    }

    @Test fun oneIdPerDoseAndOldOnesSkipped() {
        assertEquals("missed-42-20261217-0800", CaregiverAlert.messageId(42, day, eight))
        assertFalse(CaregiverAlert.tooLate(day, eight, day.atTime(19, 0)))
        assertTrue(CaregiverAlert.tooLate(day, eight, LocalDateTime.of(2026, 12, 18, 7, 0)))
    }
}
