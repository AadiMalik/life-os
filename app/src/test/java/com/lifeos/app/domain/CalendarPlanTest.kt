package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class CalendarPlanTest {
    @Test fun december2026StartsOnTuesday() {
        val w = CalendarPlan.weeks(YearMonth.of(2026, 12))
        assertEquals(5, w.size)
        assertNull(w[0][0])
        assertEquals(LocalDate.of(2026, 12, 1), w[0][1])
        assertEquals(LocalDate.of(2026, 12, 31), w[4][3])
        assertNull(w[4][6])
        // Sunday-first weeks move everything one place.
        assertEquals(LocalDate.of(2026, 12, 1), CalendarPlan.weeks(YearMonth.of(2026, 12), DayOfWeek.SUNDAY)[0][2])
    }

    @Test fun leapBirthdays() {
        assertEquals(LocalDate.of(2027, 2, 28), CalendarPlan.birthdayIn(LocalDate.of(2000, 2, 29), 2027))
        assertEquals(LocalDate.of(2028, 2, 29), CalendarPlan.birthdayIn(LocalDate.of(2000, 2, 29), 2028))
    }

    @Test fun timedFirst() {
        val d = LocalDate.of(2026, 12, 17)
        val day = CalendarPlan.byDay(
            listOf(CalItem(d, CalKind.Bill, "LESCO"), CalItem(d, CalKind.Appointment, "Dr. Saima", time = LocalTime.of(17, 0)), CalItem(d, CalKind.Appointment, "Lab", time = LocalTime.of(9, 0))),
        ).getValue(d)
        assertEquals(listOf("Lab", "Dr. Saima", "LESCO"), day.map { it.title })
    }
}
