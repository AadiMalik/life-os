package com.lifeos.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

enum class CalKind { Appointment, Bill, Document, Vaccine, Birthday }

/**
 * One dated thing on the calendar. [ref] is what to open (appointment's member, bill, document,
 * child); [done] is a past appointment marked done or a paid bill.
 */
data class CalItem(val date: LocalDate, val kind: CalKind, val title: String, val who: String = "", val time: LocalTime? = null, val ref: Long = 0, val done: Boolean = false)

object CalendarPlan {
    /** The month as weeks of 7 days starting on [firstDay]; days outside the month are null. */
    fun weeks(month: YearMonth, firstDay: DayOfWeek = DayOfWeek.MONDAY): List<List<LocalDate?>> {
        val first = month.atDay(1)
        val lead = ((first.dayOfWeek.value - firstDay.value) + 7) % 7
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        return (cells + List((7 - cells.size % 7) % 7) { null }).chunked(7)
    }

    /** A birthday falls on the same day every year (29 Feb on 28 Feb in other years). */
    fun birthdayIn(birth: LocalDate, year: Int): LocalDate =
        if (birth.monthValue == 2 && birth.dayOfMonth == 29 && !java.time.Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else birth.withYear(year)

    /** The items of each day, timed ones first by time, then the rest by kind. */
    fun byDay(items: List<CalItem>): Map<LocalDate, List<CalItem>> =
        items.groupBy { it.date }.mapValues { (_, l) -> l.sortedWith(compareBy<CalItem>({ it.time == null }, { it.time }, { it.kind.ordinal }, { it.title })) }
}
