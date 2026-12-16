package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class VitalsTest {
    private val now = LocalDateTime.of(2026, 12, 16, 9, 0)

    @Test fun sugarAndWeightNumbers() {
        assertEquals(VitalReading(132.0), Vitals.parse(VitalType.Sugar, " 132 ").first)
        assertEquals(VitalReading(72.5), Vitals.parse(VitalType.Weight, "72,5").first)
        assertEquals(VitalProblem.Empty, Vitals.parse(VitalType.Sugar, "").second)
        assertEquals(VitalProblem.NotANumber, Vitals.parse(VitalType.Sugar, "high").second)
        assertEquals(VitalProblem.OutOfRange, Vitals.parse(VitalType.Sugar, "1200").second)
        assertEquals(VitalProblem.OutOfRange, Vitals.parse(VitalType.Weight, "0").second)
        assertEquals(VitalReading(64.5), Vitals.parse(VitalType.Height, "64.5").first)
        assertEquals(VitalProblem.OutOfRange, Vitals.parse(VitalType.Height, "500").second)
    }

    @Test fun bloodPressureInTwoBoxesOrOne() {
        assertEquals(VitalReading(128.0, 82.0), Vitals.parse(VitalType.BloodPressure, "128", "82").first)
        assertEquals(VitalReading(120.0, 80.0), Vitals.parse(VitalType.BloodPressure, "120 / 80").first)
        assertEquals(VitalProblem.Empty, Vitals.parse(VitalType.BloodPressure, "120").second)
        assertEquals(VitalProblem.BpOrder, Vitals.parse(VitalType.BloodPressure, "80", "120").second)
    }

    @Test fun timesMustNotBeInTheFuture() {
        assertEquals(now.minusHours(1), Vitals.parseTime("2026-12-16 08:00", now).first)
        assertEquals(now.plusMinutes(3), Vitals.parseTime("2026-12-16 09:03", now).first)
        assertEquals(VitalProblem.FutureTime, Vitals.parseTime("2026-12-16 10:00", now).second)
        assertEquals(VitalProblem.BadTime, Vitals.parseTime("16/12/2026", now).second)
    }

    @Test fun formatting() {
        assertEquals("132", Vitals.format(VitalType.Sugar, 132.0))
        assertEquals("128/82", Vitals.format(VitalType.BloodPressure, 128.0, 82.0))
        assertEquals("72.5", Vitals.format(VitalType.Weight, 72.5))
        assertEquals("72", Vitals.format(VitalType.Weight, 72.0))
    }

    @Test fun windowKeepsRecentReadingsOldestFirst() {
        val pts = listOf(
            VitalPoint(now.minusDays(1), 120.0), VitalPoint(now.minusDays(10), 140.0), VitalPoint(now.minusDays(3), 110.0),
        )
        assertEquals(listOf(110.0, 120.0), Vitals.window(pts, 7, now).map { it.value })
        assertEquals(3, Vitals.window(pts, 30, now).size)
    }

    @Test fun summaryOfReadings() {
        val s = Vitals.summary(listOf(VitalPoint(now, 130.0, 85.0), VitalPoint(now, 120.0, 80.0), VitalPoint(now, 140.0, 90.0)))!!
        assertEquals(3, s.count)
        assertEquals(130.0, s.average, 0.001)
        assertEquals(85.0, s.average2!!, 0.001)
        assertEquals(120.0, s.lowest.value, 0.0)
        assertEquals(140.0, s.highest.value, 0.0)
        assertNull(Vitals.summary(emptyList()))
    }

    @Test fun axisUsesRoundSteps() {
        assertEquals(listOf(100.0, 120.0, 140.0, 160.0, 180.0), Vitals.axis(listOf(104.0, 171.0)))
        assertEquals(listOf(70.0, 71.0, 72.0, 73.0, 74.0, 75.0), Vitals.axis(listOf(70.4, 74.2)))
        val flat = Vitals.axis(listOf(72.0))
        assert(flat.first() < 72.0 && flat.last() > 72.0)
    }

    @Test fun xPositionInTheWindow() {
        assertEquals(0.5f, Vitals.fraction(now.minusDays(1), now.minusDays(2), now), 0.001f)
        assertEquals(0f, Vitals.fraction(now.minusDays(5), now.minusDays(2), now), 0.001f)
    }
}
