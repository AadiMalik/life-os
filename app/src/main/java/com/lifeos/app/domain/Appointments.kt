package com.lifeos.app.domain

import java.time.LocalDateTime

enum class AppointmentProblem { TitleMissing, BadTime, PastTime }

/** A doctor's visit as the reminder planner sees it. */
data class AppointmentSlot(val id: Long, val at: LocalDateTime, val remindBefore: Int?, val done: Boolean)

/** Rules for appointments and their reminders. Pure, so they are tested without a phone. */
object Appointments {
    /** Reminder choices in minutes before the visit; null = no reminder. */
    val REMIND_OPTIONS: List<Int?> = listOf(null, 30, 60, 180, 1440)
    const val DEFAULT_REMIND = 60

    /** New appointments must be ahead of now (a minute's slack for the clock). */
    fun check(title: String, time: String, now: LocalDateTime, allowPast: Boolean = false): AppointmentProblem? {
        if (title.isBlank()) return AppointmentProblem.TitleMissing
        val at = parseTime(time) ?: return AppointmentProblem.BadTime
        if (!allowPast && at.isBefore(now.minusMinutes(1))) return AppointmentProblem.PastTime
        return null
    }

    /** "2026-12-20 17:30". */
    fun parseTime(text: String): LocalDateTime? =
        try { LocalDateTime.parse(text.trim(), Vitals.DATE_TIME) } catch (_: java.time.format.DateTimeParseException) { null }

    fun remindAt(slot: AppointmentSlot): LocalDateTime? = slot.remindBefore?.let { slot.at.minusMinutes(it.toLong()) }

    /** Reminders still to ring: open visits whose reminder time is after [now]. */
    fun reminders(slots: List<AppointmentSlot>, now: LocalDateTime): List<Pair<AppointmentSlot, LocalDateTime>> =
        slots.filter { !it.done }.mapNotNull { s -> remindAt(s)?.takeIf { it.isAfter(now) }?.let { s to it } }.sortedBy { it.second }

    /** Visits not yet over, soonest first; a visit stays "upcoming" for an hour after it starts. */
    fun <T> upcoming(items: List<T>, at: (T) -> LocalDateTime, done: (T) -> Boolean, now: LocalDateTime): List<T> =
        items.filter { !done(it) && at(it).isAfter(now.minusHours(1)) }.sortedBy(at)

    /** Everything else, newest first. */
    fun <T> past(items: List<T>, at: (T) -> LocalDateTime, done: (T) -> Boolean, now: LocalDateTime): List<T> {
        val up = upcoming(items, at, done, now).toSet()
        return items.filter { it !in up }.sortedByDescending(at)
    }

    /** Ids for alarms and notifications, above every dose id (doses use 0 to 1.44 billion). */
    fun requestCode(id: Long): Int = 1_500_000_000 + (id % 600_000_000).toInt()
}
