package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class BillsTest {
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun status() {
        assertEquals(BillStatus.Paid, Bills.status(today.minusDays(5), true, today))
        assertEquals(BillStatus.Overdue, Bills.status(today.minusDays(1), false, today))
        assertEquals(BillStatus.DueToday, Bills.status(today, false, today))
        assertEquals(BillStatus.DueSoon, Bills.status(today.plusDays(3), false, today))
        assertEquals(BillStatus.Upcoming, Bills.status(today.plusDays(4), false, today))
    }

    @Test fun alertsBeforeAndOnTheDueDate() {
        val now = LocalDateTime.of(2026, 12, 16, 10, 0)
        val slots = listOf(
            BillSlot(1, LocalDate.of(2026, 12, 18), paid = false, remindDaysBefore = 2), // early alert was 16th 9:00, already past
            BillSlot(2, LocalDate.of(2026, 12, 25), paid = false, remindDaysBefore = 3),
            BillSlot(3, LocalDate.of(2026, 12, 20), paid = true, remindDaysBefore = 2),
            BillSlot(4, LocalDate.of(2026, 12, 30), paid = false, remindDaysBefore = 0),
        )
        val a = Bills.alerts(slots, now).map { Triple(it.first.id, it.second, it.third) }
        assertEquals(
            listOf(
                Triple(1L, 1, LocalDateTime.of(2026, 12, 18, 9, 0)),
                Triple(2L, 0, LocalDateTime.of(2026, 12, 22, 9, 0)),
                Triple(2L, 1, LocalDateTime.of(2026, 12, 25, 9, 0)),
                Triple(4L, 1, LocalDateTime.of(2026, 12, 30, 9, 0)),
            ),
            a,
        )
    }

    @Test fun requestCodesStayInTheirOwnRange() {
        val codes = listOf(0L, 1L, 89_999_999L, 5_000_000_000L).flatMap { id -> (0..1).map { Bills.requestCode(id, it) } }
        assertTrue(codes.all { it in -1_630_000_000..-1_450_000_000 })
        assertEquals(codes.size, codes.toSet().size)
        // Refill alarms start at Int.MIN_VALUE and stay below Int.MIN_VALUE + 500,000,000.
        assertTrue(codes.all { it > Int.MIN_VALUE + 500_000_000 })
    }

    @Test fun payableAndNextMonth() {
        val due = LocalDate.of(2026, 12, 18)
        assertEquals(7450L, Bills.payable(7450, 8195, due, due))
        assertEquals(8195L, Bills.payable(7450, 8195, due, due.plusDays(1)))
        assertEquals(7450L, Bills.payable(7450, null, due, due.plusDays(1)))
        assertEquals(LocalDate.of(2027, 2, 28) to YearMonth.of(2027, 2), Bills.nextMonth(LocalDate.of(2027, 1, 31), YearMonth.of(2027, 1)))
    }

    @Test fun kindsAndForm() {
        assertEquals(BillKind.Electricity, BillKind.fromScan("Electricity"))
        assertEquals(BillKind.Phone, BillKind.fromScan("Phone & internet"))
        assertEquals(BillKind.Other, BillKind.fromScan(null))
        assertEquals(Bills.BillProblem.NameMissing, Bills.check("", "", "", ""))
        assertEquals(Bills.BillProblem.BadAmount, Bills.check("LESCO", "abc", "", "18 Dec 2026"))
        assertEquals(Bills.BillProblem.DueMissing, Bills.check("LESCO", "7450", "", " "))
        assertEquals(Bills.BillProblem.BadDate, Bills.check("LESCO", "7450", "", "soon"))
        assertNull(Bills.check("LESCO", "7,450", "8195", "18-12-2026"))
    }
}
