package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Kinds of bill, with the short tag shown on each row (as in the design). */
enum class BillKind(val tag: String) {
    Electricity("ELEC"), Gas("GAS"), Water("WATER"), Internet("NET"), Phone("PHONE"), Rent("RENT"), SchoolFee("FEE"), Committee("BC"), Other("BILL");

    companion object {
        fun fromName(name: String?): BillKind = entries.firstOrNull { it.name == name } ?: Other

        /** From the scanner's words ("Electricity", "Phone & internet"...). */
        fun fromScan(text: String?): BillKind = when {
            text == null -> Other
            text.contains("Electric", true) -> Electricity
            text.contains("Gas", true) -> Gas
            text.contains("Water", true) -> Water
            text.contains("Phone", true) -> Phone
            text.contains("Internet", true) -> Internet
            else -> Other
        }
    }
}

enum class BillStatus { Paid, Overdue, DueToday, DueSoon, Upcoming }

/** What the reminder planner needs about a bill. */
data class BillSlot(val id: Long, val due: LocalDate, val paid: Boolean, val remindDaysBefore: Int)

object Bills {
    /** Bill alerts ring at this time of day. */
    val ALERT_TIME: LocalTime = LocalTime.of(9, 0)
    const val SOON_DAYS = 3L
    val REMIND_OPTIONS = listOf(0, 1, 2, 3, 7)
    const val DEFAULT_REMIND = 2

    fun status(due: LocalDate, paid: Boolean, today: LocalDate): BillStatus = when {
        paid -> BillStatus.Paid
        due.isBefore(today) -> BillStatus.Overdue
        due == today -> BillStatus.DueToday
        ChronoUnit.DAYS.between(today, due) <= SOON_DAYS -> BillStatus.DueSoon
        else -> BillStatus.Upcoming
    }

    fun daysBetween(from: LocalDate, to: LocalDate) = ChronoUnit.DAYS.between(from, to)

    /**
     * Alerts still to ring for unpaid bills: one [BillSlot.remindDaysBefore] days ahead and one on
     * the due date, both at [ALERT_TIME]. Index 0 is the early one, 1 the due-day one.
     */
    fun alerts(slots: List<BillSlot>, now: LocalDateTime): List<Triple<BillSlot, Int, LocalDateTime>> =
        slots.filter { !it.paid }.flatMap { s ->
            buildList {
                if (s.remindDaysBefore > 0) add(Triple(s, 0, s.due.minusDays(s.remindDaysBefore.toLong()).atTime(ALERT_TIME)))
                add(Triple(s, 1, s.due.atTime(ALERT_TIME)))
            }
        }.filter { it.third.isAfter(now) }.sortedBy { it.third }

    /** Alarm request codes: a negative range no other alarm uses (doses are positive, refills near Int.MIN). */
    fun requestCode(id: Long, which: Int): Int = -1_450_000_000 - (id % 90_000_000).toInt() * 2 - which

    /** The amount to pay today: the after-due amount once the due date has passed, if the bill has one. */
    fun payable(amount: Long?, afterDue: Long?, due: LocalDate, today: LocalDate): Long? =
        if (today.isAfter(due) && afterDue != null) afterDue else amount

    /** For a monthly bill: same day next month (31 Jan -> 28/29 Feb), and the next billing month. */
    fun nextMonth(due: LocalDate, month: YearMonth?): Pair<LocalDate, YearMonth?> = due.plusMonths(1) to month?.plusMonths(1)

    enum class BillProblem { NameMissing, BadAmount, DueMissing, BadDate }

    fun check(title: String, amount: String, afterDue: String, due: String): BillProblem? = when {
        title.isBlank() -> BillProblem.NameMissing
        Rupees.parse(amount) == -1L || Rupees.parse(afterDue) == -1L -> BillProblem.BadAmount
        due.isBlank() -> BillProblem.DueMissing
        ScanReview.parseDate(due) == LocalDate.MIN -> BillProblem.BadDate
        else -> null
    }
}
