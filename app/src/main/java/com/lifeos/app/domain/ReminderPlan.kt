package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** How often a reminder comes back. */
enum class Repeat { None, Daily, Weekdays, Weekly, Monthly, Yearly;
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.name == k } ?: None }
}

/** A reminder's schedule, separate from storage so it can be tested: first day, time, repeat, optional last day. */
data class ReminderRule(val start: LocalDate, val time: LocalTime?, val repeat: Repeat, val until: LocalDate? = null)

object ReminderPlan {
    /** Every day in [from]..[to] (inclusive) on which the reminder falls. */
    fun days(rule: ReminderRule, from: LocalDate, to: LocalDate): List<LocalDate> {
        val last = listOfNotNull(to, rule.until).min()
        if (last.isBefore(rule.start) || last.isBefore(from)) return emptyList()
        if (rule.repeat == Repeat.None) return if (!rule.start.isBefore(from) && !rule.start.isAfter(last)) listOf(rule.start) else emptyList()
        val out = mutableListOf<LocalDate>()
        var d = maxOf(from, rule.start)
        while (!d.isAfter(last)) {
            if (fallsOn(rule, d)) out += d
            d = d.plusDays(1)
        }
        return out
    }

    fun fallsOn(rule: ReminderRule, d: LocalDate): Boolean {
        if (d.isBefore(rule.start) || (rule.until != null && d.isAfter(rule.until))) return false
        val s = rule.start
        return when (rule.repeat) {
            Repeat.None -> d == s
            Repeat.Daily -> true
            Repeat.Weekdays -> d.dayOfWeek.value <= 5
            Repeat.Weekly -> d.dayOfWeek == s.dayOfWeek
            // 31st → last day of shorter months; 29 Feb → 28 Feb in other years.
            Repeat.Monthly -> d.dayOfMonth == minOf(s.dayOfMonth, d.lengthOfMonth())
            Repeat.Yearly -> d.monthValue == s.monthValue && d.dayOfMonth == minOf(s.dayOfMonth, d.lengthOfMonth())
        }
    }

    /** The next time it should ring strictly after [now] (all-day reminders ring at [allDayAt]), or null when it is over. */
    fun next(rule: ReminderRule, now: LocalDateTime, allDayAt: LocalTime = LocalTime.of(9, 0), done: Set<LocalDate> = emptySet()): LocalDateTime? {
        val at = rule.time ?: allDayAt
        var d = maxOf(rule.start, now.toLocalDate())
        // A daily reminder over ~2 years is enough to search; yearly ones need up to 8 years for 29 Feb.
        val stop = now.toLocalDate().plusYears(if (rule.repeat == Repeat.Yearly) 8 else 2)
        while (!d.isAfter(stop)) {
            if (rule.until != null && d.isAfter(rule.until)) return null
            if (fallsOn(rule, d) && d !in done && d.atTime(at).isAfter(now)) return d.atTime(at)
            if (rule.repeat == Repeat.None && d.isAfter(rule.start)) return null
            d = d.plusDays(1)
        }
        return null
    }
}
