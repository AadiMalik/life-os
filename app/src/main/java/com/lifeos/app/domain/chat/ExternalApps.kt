package com.lifeos.app.domain.chat

/** Plain links to other apps (no integration, nothing shared with them by Life OS). */
object ExternalApps {
    /** Starts a new Google Meet; the user shares its link in the chat. */
    const val MEET_NEW = "https://meet.google.com/new"

    /** Country calling codes for local numbers that start with 0 (by the phone's country). */
    private val CALLING = mapOf(
        "PK" to "92", "IN" to "91", "BD" to "880", "AE" to "971", "SA" to "966", "QA" to "974", "KW" to "965",
        "OM" to "968", "BH" to "973", "GB" to "44", "US" to "1", "CA" to "1", "AU" to "61", "DE" to "49",
        "FR" to "33", "IT" to "39", "ES" to "34", "TR" to "90", "MY" to "60", "CN" to "86", "AF" to "93",
    )

    /**
     * A phone number in WhatsApp's form (country code + number, digits only), or null when it cannot tell.
     * [country] is the phone's own country (ISO code), used for numbers written the local way.
     */
    fun whatsAppNumber(raw: String, country: String?): String? {
        val t = raw.trim()
        val digits = t.filter(Char::isDigit)
        val full = when {
            t.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("0") -> CALLING[country?.uppercase()]?.let { it + digits.drop(1) } ?: return null
            // "3001234567" in Pakistan, "9876543210" in India: a local number without its 0.
            digits.length in 7..10 -> CALLING[country?.uppercase()]?.let { it + digits } ?: return null
            else -> digits
        }
        return full.takeIf { it.length in 8..15 && !it.startsWith("0") }
    }

    fun whatsAppLink(number: String) = "https://wa.me/$number"
}
