package com.lifeos.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

enum class CalKind { Appointment, Bill, Document, Vaccine, Birthday, Medicine, Reminder, Task, Meeting, FollowUp, Patient, Class }

/** Done (green ✓), missed (red), still to come, or just information (birthday, expiry, class). */
enum class CalStatus { Done, Missed, Upcoming, Info }

/** Day, week or month on the calendar screen. */
enum class CalView { Day, Week, Month }

/**
 * One dated thing on the calendar. [ref] is what to open (appointment's member, bill, document,
 * child); [done] is a past appointment marked done or a paid bill.
 */
data class CalItem(val date: LocalDate, val kind: CalKind, val title: String, val who: String = "", val time: LocalTime? = null, val ref: Long = 0, val done: Boolean = false)

/** Kinds the user can tick done right on the calendar. */
val CalKind.tickable: Boolean get() = this == CalKind.Medicine || this == CalKind.Reminder || this == CalKind.Task || this == CalKind.Meeting || this == CalKind.FollowUp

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

    /** Green, red or plain: past and not done is missed; birthdays, expiries and classes are information. */
    fun status(i: CalItem, now: java.time.LocalDateTime): CalStatus {
        if (i.done) return CalStatus.Done
        if (i.kind == CalKind.Birthday || i.kind == CalKind.Document || i.kind == CalKind.Class) return CalStatus.Info
        // An untimed item is missed only once its day is over; a timed one an hour after its time.
        val due = i.time?.let { i.date.atTime(it).plusHours(1) } ?: i.date.plusDays(1).atStartOfDay()
        return if (due.isAfter(now)) CalStatus.Upcoming else CalStatus.Missed
    }

    /** The days a view shows around [day]: one day, the week (from [firstDay]) or the whole month. */
    fun range(view: CalView, day: LocalDate, firstDay: DayOfWeek = DayOfWeek.MONDAY): Pair<LocalDate, LocalDate> = when (view) {
        CalView.Day -> day to day
        CalView.Week -> {
            val start = day.minusDays(((day.dayOfWeek.value - firstDay.value + 7) % 7).toLong())
            start to start.plusDays(6)
        }
        CalView.Month -> YearMonth.from(day).let { it.atDay(1) to it.atEndOfMonth() }
    }

    /** Moves by one unit of the view (‹ / ›). */
    fun shift(view: CalView, day: LocalDate, by: Long): LocalDate = when (view) {
        CalView.Day -> day.plusDays(by)
        CalView.Week -> day.plusWeeks(by)
        CalView.Month -> day.plusMonths(by).withDayOfMonth(1)
    }

    /** Done / missed / to-come counts, for the summary line. */
    fun counts(items: List<CalItem>, now: java.time.LocalDateTime): Map<CalStatus, Int> =
        items.groupingBy { status(it, now) }.eachCount()
}
