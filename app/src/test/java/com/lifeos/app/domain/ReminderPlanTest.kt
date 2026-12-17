package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ReminderPlanTest {
    private val d = { s: String -> LocalDate.parse(s) }

    @Test fun oneOffFallsOnItsDayOnly() {
        val r = ReminderRule(d("2026-12-20"), LocalTime.of(18, 0), Repeat.None)
        assertEquals(listOf(d("2026-12-20")), ReminderPlan.days(r, d("2026-12-01"), d("2026-12-31")))
        assertEquals(emptyList<LocalDate>(), ReminderPlan.days(r, d("2027-01-01"), d("2027-01-31")))
        assertEquals(LocalDateTime.parse("2026-12-20T18:00"), ReminderPlan.next(r, LocalDateTime.parse("2026-12-17T10:00")))
        assertNull(ReminderPlan.next(r, LocalDateTime.parse("2026-12-20T18:00")))
    }

    @Test fun repeats() {
        val weekdays = ReminderRule(d("2026-12-14"), null, Repeat.Weekdays) // Monday
        assertEquals(5, ReminderPlan.days(weekdays, d("2026-12-14"), d("2026-12-20")).size)
        val weekly = ReminderRule(d("2026-12-16"), null, Repeat.Weekly) // Wednesday
        assertEquals(listOf(d("2026-12-16"), d("2026-12-23"), d("2026-12-30")), ReminderPlan.days(weekly, d("2026-12-01"), d("2026-12-31")))
        val monthly = ReminderRule(d("2026-01-31"), null, Repeat.Monthly)
        assertEquals(listOf(d("2026-02-28")), ReminderPlan.days(monthly, d("2026-02-01"), d("2026-02-28")))
        val yearly = ReminderRule(d("2024-02-29"), null, Repeat.Yearly)
        assertEquals(listOf(d("2027-02-28")), ReminderPlan.days(yearly, d("2027-02-01"), d("2027-02-28")))
        val daily = ReminderRule(d("2026-12-01"), LocalTime.of(7, 0), Repeat.Daily, until = d("2026-12-10"))
        assertEquals(10, ReminderPlan.days(daily, d("2026-11-01"), d("2026-12-31")).size)
    }

    @Test fun nextSkipsDoneDaysAndStopsAfterTheLastDay() {
        val daily = ReminderRule(d("2026-12-01"), LocalTime.of(7, 0), Repeat.Daily, until = d("2026-12-18"))
        val now = LocalDateTime.parse("2026-12-17T06:00")
        assertEquals(LocalDateTime.parse("2026-12-17T07:00"), ReminderPlan.next(daily, now))
        assertEquals(LocalDateTime.parse("2026-12-18T07:00"), ReminderPlan.next(daily, now, done = setOf(d("2026-12-17"))))
        assertNull(ReminderPlan.next(daily, LocalDateTime.parse("2026-12-18T08:00")))
        val allDay = ReminderRule(d("2026-12-17"), null, Repeat.None)
        assertEquals(LocalDateTime.parse("2026-12-17T09:00"), ReminderPlan.next(allDay, now))
    }
}
