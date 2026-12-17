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

    @Test fun statusIsDoneMissedUpcomingOrInfo() {
        val now = java.time.LocalDateTime.of(2026, 12, 17, 13, 0)
        val d = LocalDate.of(2026, 12, 17)
        assertEquals(CalStatus.Done, CalendarPlan.status(CalItem(d, CalKind.Medicine, "M", time = LocalTime.of(8, 0), done = true), now))
        assertEquals(CalStatus.Missed, CalendarPlan.status(CalItem(d, CalKind.Medicine, "M", time = LocalTime.of(8, 0)), now))
        // An hour of grace after the time, and untimed items only after their day.
        assertEquals(CalStatus.Upcoming, CalendarPlan.status(CalItem(d, CalKind.Reminder, "R", time = LocalTime.of(12, 30)), now))
        assertEquals(CalStatus.Upcoming, CalendarPlan.status(CalItem(d, CalKind.Task, "T"), now))
        assertEquals(CalStatus.Missed, CalendarPlan.status(CalItem(d.minusDays(1), CalKind.Task, "T"), now))
        assertEquals(CalStatus.Info, CalendarPlan.status(CalItem(d.minusDays(1), CalKind.Birthday, "B"), now))
        assertEquals(CalStatus.Info, CalendarPlan.status(CalItem(d.minusDays(1), CalKind.Class, "C", time = LocalTime.of(9, 0)), now))
    }

    @Test fun viewsCoverTheRightDays() {
        val d = LocalDate.of(2026, 12, 17) // Thursday
        assertEquals(d to d, CalendarPlan.range(CalView.Day, d))
        assertEquals(LocalDate.of(2026, 12, 14) to LocalDate.of(2026, 12, 20), CalendarPlan.range(CalView.Week, d))
        assertEquals(LocalDate.of(2026, 12, 13) to LocalDate.of(2026, 12, 19), CalendarPlan.range(CalView.Week, d, DayOfWeek.SUNDAY))
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31), CalendarPlan.range(CalView.Month, d))
        assertEquals(LocalDate.of(2026, 12, 24), CalendarPlan.shift(CalView.Week, d, 1))
        assertEquals(LocalDate.of(2027, 1, 1), CalendarPlan.shift(CalView.Month, d, 1))
        assertEquals(LocalDate.of(2026, 12, 16), CalendarPlan.shift(CalView.Day, d, -1))
    }
}
