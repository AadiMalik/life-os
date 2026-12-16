package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DocumentsTest {
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun status() {
        assertEquals(DocStatus.NoExpiry, Documents.status(null, today))
        assertEquals(DocStatus.Expired, Documents.status(today.minusDays(1), today))
        assertEquals(DocStatus.Urgent, Documents.status(today, today))
        assertEquals(DocStatus.Urgent, Documents.status(today.plusDays(30), today))
        assertEquals(DocStatus.Soon, Documents.status(today.plusDays(31), today))
        assertEquals(DocStatus.Soon, Documents.status(today.plusDays(90), today))
        assertEquals(DocStatus.Valid, Documents.status(today.plusDays(91), today))
    }

    @Test fun monthsLeft() {
        assertEquals(3L, Documents.monthsLeft(LocalDate.of(2027, 3, 12), today))
        assertEquals(1L, Documents.monthsLeft(today.plusDays(5), today))
    }

    @Test fun alertsBeforeLastCallAndOnTheDay() {
        val nine = LocalTime.of(9, 0)
        val s = DocSlot(1, LocalDate.of(2027, 3, 12), 30)
        val a = Documents.alerts(listOf(s), today.atTime(10, 0))
        assertEquals(listOf(LocalDate.of(2027, 2, 10), LocalDate.of(2027, 3, 5), LocalDate.of(2027, 3, 12)).map { it.atTime(nine) }, a.map { it.third })
        assertEquals(listOf(0, 2, 1), a.map { it.second })
        // Seven days ahead: no separate last call. Past alerts are dropped.
        val week = Documents.alerts(listOf(DocSlot(2, today.plusDays(3), 7)), today.atTime(10, 0))
        assertEquals(listOf(today.plusDays(3).atTime(nine)), week.map { it.third })
        assertEquals(emptyList<Any>(), Documents.alerts(listOf(DocSlot(3, today.minusDays(1), 30)), today.atTime(10, 0)))
    }

    @Test fun requestCodesStayInTheirRange() {
        val codes = listOf(0L, 1L, 18_999_999L, 19_000_000L, Long.MAX_VALUE / 7).flatMap { id -> (0..2).map { Documents.requestCode(id, it) } }
        codes.forEach { assert(it in 1_440_000_000 until 1_499_999_999) { it } }
        assertEquals(3, (0..2).map { Documents.requestCode(5, it) }.toSet().size)
    }

    @Test fun mostUrgentIsTheSoonestExpiredOrNear() {
        val list = listOf(1L to today.plusDays(60), 2L to today.plusDays(12), 3L to today.minusDays(3), 4L to null)
        assertEquals(3L, Documents.mostUrgent(list, today))
        assertNull(Documents.mostUrgent(listOf(1L to today.plusDays(60), 4L to null), today))
    }

    @Test fun check() {
        assertEquals(Documents.DocProblem.NameMissing, Documents.check(" ", "", ""))
        assertEquals(Documents.DocProblem.BadDate, Documents.check("CNIC", "", "soon"))
        assertEquals(Documents.DocProblem.ExpiryBeforeIssue, Documents.check("CNIC", "1 Jan 2030", "1 Jan 2020"))
        assertNull(Documents.check("Matric certificate", "", ""))
        assertNull(Documents.check("CNIC", "12.03.2021", "12.03.2031"))
    }

    @Test fun kindFromScan() {
        assertEquals(DocKind.Cnic, DocKind.fromScan("CNIC"))
        assertEquals(DocKind.Licence, DocKind.fromScan("Driving licence"))
        assertEquals(DocKind.Registration, DocKind.fromScan("Vehicle registration"))
        assertEquals(DocKind.Insurance, DocKind.fromScan("Insurance"))
        assertEquals(DocKind.Other, DocKind.fromScan(null))
    }
}
