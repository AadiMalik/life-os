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

    /** "0:24", "12:05", "1:02:03". */
    fun duration(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 500) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** "820 KB", "3.4 MB". */
    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
        else -> String.format(Locale.ENGLISH, "%.1f MB", bytes / (1024.0 * 1024))
    }

    /** Photo, video or file, from what the picker says. */
    fun typeFor(mime: String?): MediaType = when {
        mime == null -> MediaType.File
        mime.startsWith("image/") && mime != "image/svg+xml" -> MediaType.Photo
        mime.startsWith("video/") -> MediaType.Video
        mime.startsWith("audio/") -> MediaType.Voice
        else -> MediaType.File
    }

    /** A name safe to show and to save in the cache (no folders). */
    fun safeName(name: String?, fallback: String): String =
        name?.substringAfterLast('/')?.replace(Regex("[\\\\:*?\"<>|\\u0000-\\u001f]"), "_")?.trim()?.take(120)?.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: fallback

    /** Rows matching the search box (name or last message, any case). */
    fun matches(query: String, vararg fields: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || fields.any { it.contains(q, ignoreCase = true) }
    }
}
