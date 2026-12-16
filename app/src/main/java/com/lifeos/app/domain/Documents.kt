package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Kinds of document, with the short tag shown on each row (as in the design). */
enum class DocKind(val tag: String) {
    Cnic("ID"), Passport("PASS"), Licence("LIC"), Registration("REG"), Insurance("INS"), Other("DOC");

    companion object {
        fun fromName(name: String?): DocKind = entries.firstOrNull { it.name == name } ?: Other

        /** From the scanner's words ("CNIC", "Driving licence", "Vehicle registration"...). */
        fun fromScan(text: String?): DocKind = when {
            text == null -> Other
            text.contains("CNIC", true) || text.contains("identity", true) -> Cnic
            text.contains("Passport", true) -> Passport
            text.contains("licen", true) -> Licence
            text.contains("registration", true) -> Registration
            text.contains("insurance", true) -> Insurance
            else -> Other
        }
    }
}

enum class DocStatus { NoExpiry, Valid, Soon, Urgent, Expired }

/** What the reminder planner needs about a document. */
data class DocSlot(val id: Long, val expiry: LocalDate, val remindDaysBefore: Int)

object Documents {
    /** Alerts ring at this time of day. */
    val ALERT_TIME: LocalTime = LocalTime.of(9, 0)
    /** Amber from three months out (passports and licences take time to renew), red from one month. */
    const val SOON_DAYS = 90L
    const val URGENT_DAYS = 30L
    val REMIND_OPTIONS = listOf(7, 30, 60, 90)
    const val DEFAULT_REMIND = 30
    /** A last alert this many days before, when the first one was earlier. */
    const val LAST_CALL_DAYS = 7

    fun status(expiry: LocalDate?, today: LocalDate): DocStatus {
        if (expiry == null) return DocStatus.NoExpiry
        val days = ChronoUnit.DAYS.between(today, expiry)
        return when {
            days < 0 -> DocStatus.Expired
            days <= URGENT_DAYS -> DocStatus.Urgent
            days <= SOON_DAYS -> DocStatus.Soon
            else -> DocStatus.Valid
        }
    }

    fun daysLeft(expiry: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(today, expiry)

    /** Whole months left, at least 1 (for "3 months"). */
    fun monthsLeft(expiry: LocalDate, today: LocalDate) = maxOf(1L, Math.round(daysLeft(expiry, today) / 30.44))

    /**
     * Alerts still to ring at [ALERT_TIME]: [DocSlot.remindDaysBefore] days ahead (index 0), a last
     * call [LAST_CALL_DAYS] days ahead when the first was earlier (index 2), and on the expiry day (index 1).
     */
    fun alerts(slots: List<DocSlot>, now: LocalDateTime): List<Triple<DocSlot, Int, LocalDateTime>> =
        slots.flatMap { s ->
            buildList {
                add(Triple(s, 0, s.expiry.minusDays(s.remindDaysBefore.toLong()).atTime(ALERT_TIME)))
                if (s.remindDaysBefore > LAST_CALL_DAYS) add(Triple(s, 2, s.expiry.minusDays(LAST_CALL_DAYS.toLong()).atTime(ALERT_TIME)))
                add(Triple(s, 1, s.expiry.atTime(ALERT_TIME)))
            }
        }.filter { it.third.isAfter(now) }.sortedBy { it.third }

    /** Alarm request codes 1_440_000_000..1_497_000_002: between dose ids and appointment ids. */
    fun requestCode(id: Long, which: Int): Int = 1_440_000_000 + (id % 19_000_000).toInt() * 3 + which

    /** The document that most needs attention: expired or within [URGENT_DAYS], soonest first. */
    fun mostUrgent(expiries: List<Pair<Long, LocalDate?>>, today: LocalDate): Long? =
        expiries.filter { (_, e) -> e != null && status(e, today).let { it == DocStatus.Urgent || it == DocStatus.Expired } }
            .minByOrNull { it.second!! }?.first

    enum class DocProblem { NameMissing, BadDate, ExpiryBeforeIssue }

    fun check(title: String, issued: String, expiry: String): DocProblem? {
        if (title.isBlank()) return DocProblem.NameMissing
        val i = ScanReview.parseDate(issued)
        val e = ScanReview.parseDate(expiry)
        return when {
            i == LocalDate.MIN || e == LocalDate.MIN -> DocProblem.BadDate
            i != null && e != null && !e.isAfter(i) -> DocProblem.ExpiryBeforeIssue
            else -> null
        }
    }
}
