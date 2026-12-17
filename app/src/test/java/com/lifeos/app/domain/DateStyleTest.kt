package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class DateStyleTest {
    private val d = LocalDate.of(2026, 12, 7)

    @Test fun eachStyleWritesTheDateItsWay() {
        assertEquals("7 Dec 2026", DateStyle.DayMonthName.format(d, Locale.ENGLISH))
        assertEquals("07/12/2026", DateStyle.DayMonthYear.format(d))
        assertEquals("12/07/2026", DateStyle.MonthDayYear.format(d))
        assertEquals("2026-12-07", DateStyle.Iso.format(d))
    }

    @Test fun unknownOrMissingKeyFallsBackToTheDefault() {
        assertEquals(DateStyle.DayMonthName, DateStyle.fromKey(null))
        assertEquals(DateStyle.DayMonthName, DateStyle.fromKey("nope"))
        assertEquals(DateStyle.Iso, DateStyle.fromKey("Iso"))
    }
}
