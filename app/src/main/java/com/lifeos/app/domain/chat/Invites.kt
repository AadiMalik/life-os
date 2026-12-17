package com.lifeos.app.domain.chat

/** A person in the phone's contacts with an email (read on the phone only). */
data class PhoneContact(val name: String, val email: String)

object Invites {
    /** Where people download the app (free, no store account needed). */
    const val LINK = "https://github.com/AadiMalik/life-os/releases/latest"

    /** Contacts to offer an invite: not found on Life OS, one row per email, by name. */
    fun notOnLifeOs(contacts: List<PhoneContact>, foundEmails: Collection<String>, max: Int = 200): List<PhoneContact> {
        val found = foundEmails.map(ChatText::normalizeEmail).toSet()
        return contacts.filter { ChatText.isEmail(it.email) }
            .map { it.copy(name = it.name.trim().ifBlank { it.email.trim() }, email = ChatText.normalizeEmail(it.email)) }
            .filter { it.email !in found }
            .distinctBy { it.email }
            .sortedBy { it.name.lowercase() }
            .take(max)
    }
}
