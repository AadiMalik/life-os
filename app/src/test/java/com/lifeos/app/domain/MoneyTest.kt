package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MoneyTest {
    private val dec = YearMonth.of(2026, 12)
    private fun d(day: Int, m: YearMonth = dec) = m.atDay(day)

    @Test fun monthSummary() {
        val lines = listOf(
            MoneyLine(d(1), 120_000, MoneyCategory.Salary, "", manualId = 1),
            MoneyLine(d(3), 8_000, MoneyCategory.Grocery, "Imtiaz", manualId = 2),
            MoneyLine(d(10), 2_000, MoneyCategory.Grocery, "", manualId = 3),
            MoneyLine(d(10), 7_450, MoneyCategory.Bills, "LESCO", billId = 9),
            MoneyLine(d(20, dec.minusMonths(1)), 50_000, MoneyCategory.Rent, "", manualId = 4),
        )
        val s = Money.summary(dec, lines, spentBefore = 15_000)
        assertEquals(120_000L, s.income)
        assertEquals(17_450L, s.spent)
        assertEquals(102_550L, s.left)
        assertEquals(listOf(MoneyCategory.Grocery to 10_000L, MoneyCategory.Bills to 7_450L), s.byCategory)
        assertEquals(listOf(d(10), d(3), d(1)), s.days.map { it.first })
        assertEquals(2, s.days.first().second.size)
    }

    @Test fun changeAndShare() {
        assertEquals(16, Money.change(17_450, 15_000))
        assertEquals(-50, Money.change(500, 1_000))
        assertNull(Money.change(500, 0))
        assertEquals(0.5f, Money.share(5, 10))
        assertEquals(0f, Money.share(5, 0))
    }

    @Test fun check() {
        val today = LocalDate.of(2026, 12, 16)
        assertNull(Money.check("1,200", "", today))
        assertNull(Money.check("15k", "16 Dec 2026", today))
        assertEquals(Money.MoneyProblem.BadAmount, Money.check("", "", today))
        assertEquals(Money.MoneyProblem.BadAmount, Money.check("0", "", today))
        assertEquals(Money.MoneyProblem.BadAmount, Money.check("abc", "", today))
        assertEquals(Money.MoneyProblem.BadDate, Money.check("100", "someday", today))
        assertEquals(Money.MoneyProblem.FutureDate, Money.check("100", "17 Dec 2026", today))
    }

    @Test fun categories() {
        assertEquals(MoneyCategory.OtherIncome, MoneyCategory.fromName("Grocery", income = true))
        assertEquals(MoneyCategory.Grocery, MoneyCategory.fromName("Grocery", income = false))
        assertEquals(MoneyCategory.entries.size, MoneyCategory.of(true).size + MoneyCategory.of(false).size)
    }
}
