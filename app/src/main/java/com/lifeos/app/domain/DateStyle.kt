package com.lifeos.app.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How dates are written in the app (Settings → Date format). Stored dates are always ISO. */
enum class DateStyle(val pattern: String) {
    /** 17 Dec 2026 — the default: no confusion between day and month. */
    DayMonthName("d MMM yyyy"),
    /** 17/12/2026 — as written in Pakistan, India, UK. */
    DayMonthYear("dd/MM/yyyy"),
    /** 12/17/2026 — as written in the US. */
    MonthDayYear("MM/dd/yyyy"),
    /** 2026-12-17 */
    Iso("yyyy-MM-dd");

    fun format(d: LocalDate, locale: Locale = Locale.getDefault()): String =
        d.format(DateTimeFormatter.ofPattern(pattern, if (this == DayMonthName) locale else Locale.ENGLISH))

    companion object {
        fun fromKey(k: String?) = entries.firstOrNull { it.name == k } ?: DayMonthName
    }
}
