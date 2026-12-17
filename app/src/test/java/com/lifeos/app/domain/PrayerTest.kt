package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PrayerTest {
    private val lahore = PrayerCities.all.first { it.name == "Lahore" }

    private fun near(expected: String, actual: LocalDateTime, minutes: Long = 4) {
        val e = actual.toLocalDate().atTime(LocalTime.parse(expected))
        assertTrue("expected about $expected, got ${actual.toLocalTime()}", Duration.between(e, actual).abs().toMinutes() <= minutes)
    }

    @Test fun lahoreInDecember() {
        val t = PrayerTimes.forDay(LocalDate.of(2026, 12, 17), lahore)
        // As in Lahore timetables for mid-December (before any minutes they add for caution).
        near("05:30", t.getValue(PrayerName.Fajr))
        near("06:56", t.getValue(PrayerName.Sunrise))
        near("11:59", t.getValue(PrayerName.Dhuhr))
        near("15:25", t.getValue(PrayerName.Asr))
        near("17:03", t.getValue(PrayerName.Maghrib))
        near("18:30", t.getValue(PrayerName.Isha))
        assertEquals(PrayerName.entries.toList(), t.entries.sortedBy { it.value }.map { it.key })
    }

    @Test fun hanafiAsrIsLater() {
        val d = LocalDate.of(2026, 6, 21)
        val h = PrayerTimes.forDay(d, lahore, asr = AsrRule.Hanafi).getValue(PrayerName.Asr)
        val s = PrayerTimes.forDay(d, lahore, asr = AsrRule.Shafii).getValue(PrayerName.Asr)
        assertTrue(h.isAfter(s.plusMinutes(40)))
    }

    @Test fun ummAlQuraIshaIs90MinutesAfterMaghrib() {
        val t = PrayerTimes.forDay(LocalDate.of(2026, 3, 1), PrayerCities.all.first { it.name == "Makkah" }, PrayerMethod.UmmAlQura)
        assertEquals(90, Duration.between(t.getValue(PrayerName.Maghrib), t.getValue(PrayerName.Isha)).toMinutes())
    }

    @Test fun summerFarNorthStillGivesTimes() {
        val t = PrayerTimes.forDay(LocalDate.of(2026, 6, 21), PrayerCities.all.first { it.name == "Oslo" })
        assertEquals(PrayerName.entries.toList(), t.entries.sortedBy { it.value }.map { it.key })
    }

    @Test fun nextPrayerSkipsSunriseAndRollsOver() {
        val d = LocalDate.of(2026, 12, 17)
        assertEquals(PrayerName.Dhuhr, PrayerTimes.next(d.atTime(7, 30), lahore, PrayerMethod.Karachi, AsrRule.Hanafi).first)
        val (p, at) = PrayerTimes.next(d.atTime(23, 0), lahore, PrayerMethod.Karachi, AsrRule.Hanafi)
        assertEquals(PrayerName.Fajr, p)
        assertEquals(d.plusDays(1), at.toLocalDate())
    }

    @Test fun qibla() {
        assertEquals(260.4, Qibla.bearing(31.5204, 74.3587), 1.0)
        assertEquals(267.8, Qibla.bearing(24.8607, 67.0011), 1.5)
        assertEquals(119.0, Qibla.bearing(51.5074, -0.1278), 1.5)
        assertEquals(58.5, Qibla.bearing(40.7128, -74.0060), 1.5)
        assertEquals("W", Qibla.compassPoint(260.4))
        assertEquals("WSW", Qibla.compassPoint(247.0))
        assertEquals("N", Qibla.compassPoint(359.0))
    }
}
