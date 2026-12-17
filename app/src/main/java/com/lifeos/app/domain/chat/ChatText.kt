package com.lifeos.app.domain.chat

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The groups on the chat list (the user picks one per person). */
enum class ChatCircle { Family, Friends, Doctors;
    companion object { fun fromName(n: String?) = entries.firstOrNull { it.name == n } }
}

/** What the time column of a chat row says. */
sealed interface ChatWhen {
    data class Time(val text: String) : ChatWhen
    data object Yesterday : ChatWhen
    data class Weekday(val text: String) : ChatWhen
    data class Date(val text: String) : ChatWhen
}

object ChatText {
    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val hm = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private val day = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
    private val date = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val dateYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun normalizeEmail(e: String) = e.trim().lowercase(Locale.ROOT)

    fun isEmail(e: String) = email.matches(e.trim())

    /** sha256 of the trimmed, lower-cased email in hex: the server only ever sees this. */
    fun emailHash(e: String): String =
        MessageDigest.getInstance("SHA-256").digest(normalizeEmail(e).toByteArray()).joinToString("") { "%02x".format(it) }

    /** Distinct valid emails from a contact list, hashed, mapped back to the email. */
    fun hashes(emails: Collection<String>): Map<String, String> =
        emails.filter(::isEmail).map(::normalizeEmail).distinct().associateBy(::emailHash)

    /** Letter for the round avatar. */
    fun initial(name: String): String = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

    fun label(atMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): ChatWhen {
        val at = Instant.ofEpochMilli(atMillis).atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val d: LocalDate = at.toLocalDate()
        val days = ChronoUnit.DAYS.between(d, today)
        return when {
            days <= 0L -> ChatWhen.Time(at.format(hm))
            days == 1L -> ChatWhen.Yesterday
            days < 7L -> ChatWhen.Weekday(at.format(day))
            d.year == today.year -> ChatWhen.Date(at.format(date))
            else -> ChatWhen.Date(at.format(dateYear))
        }
    }

    fun time(atMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String = Instant.ofEpochMilli(atMillis).atZone(zone).format(hm)

    /** Rows matching the search box (name or last message, any case). */
    fun matches(query: String, vararg fields: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || fields.any { it.contains(q, ignoreCase = true) }
    }
}
