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

    fun format(time: LocalTime): String {
        val h = time.hour % 12
        return "%d:%02d %s".format(if (h == 0) 12 else h, time.minute, if (time.hour < 12) "AM" else "PM")
    }
}
