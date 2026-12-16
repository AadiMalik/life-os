package com.lifeos.app.domain

import java.time.LocalDateTime
import java.time.LocalTime

/** Pure scheduling logic for medicines, kept free of Android so it is easy to test. */
object MedicineSchedule {

    /** Parses "08:00, 14:00" into sorted times; invalid parts are ignored. */
    fun parseTimes(csv: String): List<LocalTime> =
        csv.split(',')
            .mapNotNull { part -> runCatching { LocalTime.parse(part.trim()) }.getOrNull() }
            .distinct()
            .sorted()

    /** The next dose time at or after [now], rolling over to tomorrow's first dose. */
    fun nextDose(times: List<LocalTime>, now: LocalDateTime): LocalDateTime? {
        if (times.isEmpty()) return null
        val today = times.firstOrNull { !it.isBefore(now.toLocalTime().withSecond(0).withNano(0)) }
        return if (today != null) now.toLocalDate().atTime(today)
        else now.toLocalDate().plusDays(1).atTime(times.first())
    }

    /** Whole days of stock left at [dosesPerDay] doses a day, or null if unknown. */
    fun daysOfStockLeft(stock: Int?, dosesPerDay: Int): Int? {
        if (stock == null || dosesPerDay <= 0) return null
        return stock / dosesPerDay
    }

    /** True when the stock should trigger a refill reminder. */
    fun needsRefill(stock: Int?, dosesPerDay: Int, warnDays: Int = 3): Boolean {
        val days = daysOfStockLeft(stock, dosesPerDay) ?: return false
        return days <= warnDays
    }

    /**
     * Whether taking a dose that moved stock from [before] to [after] should warn the user.
     * Warns once when stock first drops to [warnDays] days or less, and again when it runs out,
     * so the user is not nagged after every dose.
     */
    fun refillAlert(before: Int?, after: Int?, dosesPerDay: Int, warnDays: Int = 3): RefillAlert? {
        if (before == null || after == null || after >= before) return null
        if (after == 0) return RefillAlert.Out
        val wasLow = needsRefill(before, dosesPerDay, warnDays)
        return if (!wasLow && needsRefill(after, dosesPerDay, warnDays)) RefillAlert.Low else null
    }

    fun format(time: LocalTime): String {
        val h = time.hour % 12
        return "%d:%02d %s".format(if (h == 0) 12 else h, time.minute, if (time.hour < 12) "AM" else "PM")
    }
}

enum class RefillAlert { Low, Out }
