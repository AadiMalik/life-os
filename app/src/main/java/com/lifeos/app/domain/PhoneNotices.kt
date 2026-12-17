package com.lifeos.app.domain

/** A notification on the phone right now, as the assistant sees it (read only when asked; never stored). */
data class PhoneNotice(
    val pkg: String,
    val app: String,
    val category: String?,
    val title: String,
    val text: String,
    /** Each message line of a conversation notification (MessagingStyle), oldest first. */
    val lines: List<Pair<String, String>> = emptyList(),
    val atMillis: Long = 0,
    val summary: Boolean = false,
)

data class MissedCall(val who: String, val atMillis: Long)
data class NewMessage(val from: String, val app: String, val text: String, val atMillis: Long)

/**
 * Finds missed calls and new messages among the phone's notifications. This needs only
 * notification access (no call-log permission, which Play allows only for phone apps).
 */
object PhoneNotices {
    private val dialers = setOf(
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer", "com.android.phone",
        "com.android.server.telecom", "com.android.incallui", "com.oneplus.dialer", "com.miui.securitycenter", "com.android.contacts",
    )
    private val messengers = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging", "com.samsung.android.messaging",
        "com.android.mms", "org.telegram.messenger", "com.facebook.orca", "org.thoughtcrime.securesms", "com.imo.android.imoim",
    )
    private val missedWords = listOf("missed call", "missed voice call", "missed video call", "مسڈ کال", "چھوٹی ہوئی کال", "missed calls")

    private fun isMissed(n: PhoneNotice): Boolean {
        val words = (n.title + " " + n.text).lowercase()
        return n.category == "missed_call" || (n.pkg in dialers || n.pkg in messengers) && missedWords.any { it in words }
    }

    /** Newest first; the caller's name is whichever line is not "Missed call". */
    fun missedCalls(all: List<PhoneNotice>): List<MissedCall> = all.filter { !it.summary && isMissed(it) }.map { n ->
        val name = listOf(n.title, n.text).map { it.trim() }.firstOrNull { t -> t.isNotEmpty() && missedWords.none { it in t.lowercase() } }
        MissedCall(name ?: n.title.trim(), n.atMillis)
    }.sortedByDescending { it.atMillis }

    /** New messages from chat and SMS apps, newest first, at most [max]. */
    fun messages(all: List<PhoneNotice>, ownPackage: String, max: Int = 6): List<NewMessage> = all
        .filter { !it.summary && it.pkg != ownPackage && !isMissed(it) && (it.category == "msg" || it.pkg in messengers) }
        .flatMap { n ->
            if (n.lines.isNotEmpty()) n.lines.map { (who, text) -> NewMessage(who.ifBlank { n.title }, n.app, text, n.atMillis) }
            else listOf(NewMessage(n.title, n.app, n.text, n.atMillis))
        }
        .filter { it.text.isNotBlank() }
        .sortedByDescending { it.atMillis }
        .take(max)
}
