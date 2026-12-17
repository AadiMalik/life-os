package com.lifeos.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Everyday tools. Every profession can use every tool (a business owner may also teach, a doctor
 * also keeps tasks); the profession only decides which one Home shows first. Grocery and budget
 * use Notes and Money.
 */
enum class ToolKind(
    /** Which fields the add / edit form shows. */
    val phone: Boolean = false, val group: Boolean = false, val date: Boolean = false, val time: Boolean = false,
    val endTime: Boolean = false, val weekday: Boolean = false, val done: Boolean = false,
) {
    Patients(phone = true, date = true, time = true),
    Timetable(time = true, endTime = true, weekday = true),
    Pupils(group = true),
    FollowUps(phone = true, date = true, done = true),
    Tasks(group = true, date = true, done = true),
    /** Meetings: who / what, place, date and time; ticked when held. */
    Meetings(group = true, date = true, time = true, done = true),
}

/** A tool line in plain values, so the rules below need no database. */
data class ToolLine(
    val id: Long, val title: String, val detail: String = "", val group: String = "", val date: LocalDate? = null,
    val time: LocalTime? = null, val endTime: LocalTime? = null, val weekday: Int? = null, val done: Boolean = false,
)

object ProfessionTools {
    /** Today's classes in order of time (student timetable). */
    fun classesOn(lines: List<ToolLine>, day: LocalDate): List<ToolLine> =
        lines.filter { it.weekday == day.dayOfWeek.value }.sortedBy { it.time ?: LocalTime.MAX }

    /** Patients to see on [day], by time. */
    fun patientsOn(lines: List<ToolLine>, day: LocalDate): List<ToolLine> =
        lines.filter { it.date == day }.sortedBy { it.time ?: LocalTime.MAX }

    /** Open follow-ups / tasks that are late or due by [day], the latest-due last; then open ones with no date. */
    fun dueBy(lines: List<ToolLine>, day: LocalDate): List<ToolLine> =
        lines.filter { !it.done && it.date != null && !it.date.isAfter(day) }.sortedBy { it.date }

    fun overdue(lines: List<ToolLine>, day: LocalDate): Int = lines.count { !it.done && it.date != null && it.date.isBefore(day) }

    /** Pupils by class, classes in name order. */
    fun classes(pupils: List<ToolLine>): Map<String, List<ToolLine>> =
        pupils.groupBy { it.group.trim().ifEmpty { "—" } }.toSortedMap().mapValues { (_, l) -> l.sortedBy { it.title.lowercase() } }

    /** Present / marked for one class on one day: (present, marked, in class). */
    fun attendance(pupils: List<ToolLine>, marks: Map<Long, Boolean>): Triple<Int, Int, Int> =
        Triple(pupils.count { marks[it.id] == true }, pupils.count { it.id in marks }, pupils.size)

    /** Short weekday names start on Monday, like the stored numbers. */
    val week: List<DayOfWeek> = DayOfWeek.entries
}
