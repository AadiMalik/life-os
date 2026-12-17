package com.lifeos.app.data.chat

import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.chat.ChatText

/** Finding people on the chat server (only hashes of emails leave the phone). */
interface ChatPeople {
    suspend fun matchEmails(hashes: List<String>): List<Pair<String, ChatUser>>
    suspend fun user(uid: String): ChatUser?
}

/** A Life OS user found from an email; [email] is what the phone had. */
data class FoundPerson(val uid: String, val name: String, val email: String)

class ChatDirectory(private val db: LifeOsDatabase, private val people: ChatPeople, private val now: () -> Long = System::currentTimeMillis) {
    private val dao get() = db.chatDao()

    /** Which of these emails belong to Life OS users; each one found is saved as a chat contact. */
    suspend fun find(emails: Collection<String>): List<FoundPerson> {
        val byHash = ChatText.hashes(emails)
        val found = byHash.keys.chunked(1000).flatMap { people.matchEmails(it) }
        return found.mapNotNull { (hash, u) ->
            val email = byHash[hash] ?: return@mapNotNull null
            remember(u, email)
            FoundPerson(u.uid, u.name.ifBlank { email }, email)
        }.distinctBy { it.uid }.sortedBy { it.name.lowercase() }
    }

    /** Fills in names for people who wrote first (known only by id). Network errors are ignored. */
    suspend fun refreshNames() {
        for (uid in dao.unnamed()) {
            val u = runCatching { people.user(uid) }.getOrNull() ?: continue
            if (u.name.isNotBlank()) dao.setName(uid, u.name)
        }
    }

    private suspend fun remember(u: ChatUser, email: String) {
        val mail = ChatText.normalizeEmail(email)
        val c = dao.contact(u.uid)
        if (c == null) dao.saveContact(ChatContact(u.uid, u.name.ifBlank { u.uid }, null, now(), email = mail))
        else {
            if (u.name.isNotBlank() && c.name != u.name) dao.setName(u.uid, u.name)
            if (c.email != mail) dao.setEmail(u.uid, mail)
        }
    }
}
