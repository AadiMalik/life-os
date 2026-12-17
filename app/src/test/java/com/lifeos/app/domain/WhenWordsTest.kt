package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class WhenWordsTest {
    private val today = LocalDate.of(2026, 12, 17) // Thursday

    @Test fun romanUrduDayAndTime() {
        val s = WhenWords.read("kal 5 baje doctor ke paas jana", today)
        assertEquals(today.plusDays(1), s.date)
        assertEquals(LocalTime.of(17, 0), s.time)
        assertEquals("doctor ke paas jana", s.rest)
        assertEquals(today.plusDays(2), WhenWords.read("parson subah dawai lena", today).date)
        assertEquals(LocalTime.of(9, 0), WhenWords.read("parson subah dawai lena", today).time)
    }

    @Test fun englishDatesAndRepeats() {
        val s = WhenWords.read("tomorrow at 8 pm call Bilal", today)
        assertEquals(today.plusDays(1), s.date)
        assertEquals(LocalTime.of(20, 0), s.time)
        assertEquals(Repeat.Daily, WhenWords.read("har roz 9 baje plants ko pani", today).repeat)
        val monday = WhenWords.read("every monday gym", today)
        assertEquals(Repeat.Weekly, monday.repeat)
        assertEquals(LocalDate.of(2026, 12, 21), monday.date)
        assertEquals("gym", monday.rest)
        assertEquals(LocalDate.of(2026, 12, 25), WhenWords.read("25 dec party", today).date)
        assertEquals(LocalDate.of(2027, 1, 5), WhenWords.read("fee 5/1", today).date)
        // A day already gone this year means next year.
        assertEquals(LocalDate.of(2027, 3, 1), WhenWords.read("1 march rent", today).date)
        assertEquals(LocalTime.of(14, 30), WhenWords.read("meeting 14:30", today).time)
    }

    @Test fun noWhenWordsLeavesTheTextAlone() {
        val s = WhenWords.read("Buy milk", today)
        assertEquals(null, s.date)
        assertEquals(null, s.time)
        assertEquals(Repeat.None, s.repeat)
        assertEquals("Buy milk", s.rest)
    }
}
