package com.lifeos.app.domain

import java.util.Locale

/** Someone to alert in an emergency. */
data class SosContact(val name: String, val phone: String)

/** A rough position from the phone. */
data class Fix(val lat: Double, val lng: Double, val accuracyMeters: Float?)

/** Free numbers that work across Pakistan. Shown as dial buttons; the app never calls by itself. */
enum class Helpline(val number: String) { Rescue("1122"), Police("15"), Edhi("115") }

object Emergency {
    const val MAX_CONTACTS = 5

    /** A map link any phone can open, with 5 decimals (about 1 m). */
    fun mapLink(fix: Fix): String = String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", fix.lat, fix.lng)

    /**
     * The SOS text. Plain English words so every phone and every reader can show it; the app's
     * own language is used for the screen only. Kept short enough for one or two SMS parts.
     */
    fun sosText(name: String, fix: Fix?, bloodGroup: String?): String = buildString {
        append("SOS from ").append(name.ifBlank { "Life OS user" }).append(". I need help.")
        if (fix != null) {
            append(" My location: ").append(mapLink(fix))
            fix.accuracyMeters?.let { append(" (within ").append(it.toInt().coerceAtLeast(1)).append(" m)") }
            append('.')
        } else {
            append(" Location not available; please call me.")
        }
        if (!bloodGroup.isNullOrBlank()) append(" Blood group ").append(bloodGroup).append('.')
    }

    /** "smsto:+92300...;0321..." opens the SMS app addressed to everyone at once. */
    fun smsUri(contacts: List<SosContact>): String = "smsto:" + contacts.joinToString(";") { it.phone }

    /**
     * What a stranger sees on the lock screen: who this is and how to help.
     * Lines with nothing to say are left out.
     */
    fun lockScreenLines(
        name: String,
        bloodGroup: String?,
        allergies: String?,
        conditions: String?,
        medicines: List<String>,
        contacts: List<SosContact>,
    ): List<String> = listOfNotNull(
        bloodGroup?.takeIf { it.isNotBlank() }?.let { "Blood group: $it" },
        allergies?.takeIf { it.isNotBlank() }?.let { "Allergies: $it" },
        conditions?.takeIf { it.isNotBlank() }?.let { "Conditions: $it" },
        medicines.takeIf { it.isNotEmpty() }?.let { "Medicines: " + it.joinToString(", ") },
        contacts.firstOrNull()?.let { "Call ${it.name}: ${it.phone}" },
    ).let { lines -> if (lines.isEmpty()) listOf("Emergency card of $name") else lines }

    /** Returns a cleaned contact, or null if the phone number is not usable. */
    fun contact(name: String, phone: String): SosContact? {
        val p = MemberForm.normalizePhone(phone)
        if (p.isNullOrEmpty()) return null
        return SosContact(name.trim().ifEmpty { p }, p)
    }
}
