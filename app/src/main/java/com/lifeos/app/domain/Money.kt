package com.lifeos.app.domain

import java.time.LocalDate
import java.time.YearMonth

/** What money was spent on, or where it came from. */
enum class MoneyCategory(val income: Boolean) {
    Grocery(false), Food(false), Transport(false), Bills(false), Health(false), Education(false),
    Shopping(false), Rent(false), Family(false), OtherExpense(false),
    Salary(true), Business(true), RentIncome(true), Gift(true), OtherIncome(true);

    companion object {
        fun fromName(name: String?, income: Boolean): MoneyCategory =
            entries.firstOrNull { it.name == name && it.income == income } ?: if (income) OtherIncome else OtherExpense

        fun of(income: Boolean) = entries.filter { it.income == income }
    }
}

/** One line in the money list: typed in by hand ([manualId]) or a paid bill ([billId]). */
data class MoneyLine(
    val date: LocalDate,
    val amount: Long,
    val category: MoneyCategory,
    val label: String,
    val manualId: Long? = null,
    val billId: Long? = null,
) {
    val income get() = category.income
}

data class MonthSummary(
    val month: YearMonth,
    val income: Long,
    val spent: Long,
    /** Spending by category, biggest first. */
    val byCategory: List<Pair<MoneyCategory, Long>>,
    /** Newest day first; inside a day, the order they were given. */
    val days: List<Pair<LocalDate, List<MoneyLine>>>,
    /** Spent last month, to compare. */
    val spentBefore: Long,
) {
    val left get() = income - spent
}

object Money {
    fun summary(month: YearMonth, lines: List<MoneyLine>, spentBefore: Long = 0): MonthSummary {
        val inMonth = lines.filter { YearMonth.from(it.date) == month }
        val spending = inMonth.filter { !it.income }
        return MonthSummary(
            month,
            income = inMonth.filter { it.income }.sumOf { it.amount },
            spent = spending.sumOf { it.amount },
            byCategory = spending.groupBy { it.category }.map { (c, l) -> c to l.sumOf { it.amount } }.sortedByDescending { it.second },
            days = inMonth.groupBy { it.date }.toSortedMap(compareByDescending { it }).map { it.key to it.value },
            spentBefore = spentBefore,
        )
    }

    /** Share of [part] in [whole] as a fraction 0..1 for the category bars. */
    fun share(part: Long, whole: Long): Float = if (whole <= 0) 0f else (part.toFloat() / whole).coerceIn(0f, 1f)

    /** Percent change from last month, or null when there is nothing to compare with. */
    fun change(now: Long, before: Long): Int? = if (before <= 0) null else Math.round((now - before) * 100.0 / before).toInt()

    enum class MoneyProblem { BadAmount, BadDate, FutureDate }

    /** Amount must be a positive number ("1,200", "15k", "2 lac"); the date may be blank (today) but not in the future. */
    fun check(amount: String, date: String, today: LocalDate): MoneyProblem? {
        val a = Rupees.parse(amount)
        if (a == null || a <= 0) return MoneyProblem.BadAmount
        val d = ScanReview.parseDate(date)
        return when {
            d == LocalDate.MIN -> MoneyProblem.BadDate
            d != null && d.isAfter(today) -> MoneyProblem.FutureDate
            else -> null
        }
    }
}
