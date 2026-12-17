package com.lifeos.app.data.chat

import androidx.room.withTransaction
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.ChatKeys
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.ChatPreKey
import com.lifeos.app.data.db.ChatSession
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.chat.ChatPayload
import com.lifeos.app.domain.chat.E2eException
import com.lifeos.app.domain.chat.IdentityKeys
import com.lifeos.app.domain.chat.MessageStatus
import com.lifeos.app.domain.chat.PreKeyBundle
import com.lifeos.app.domain.chat.PreKeyMessage
import com.lifeos.app.domain.chat.Session
import com.lifeos.app.domain.chat.X25519Pair
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** The chat server's HTTP side, as the engine needs it. */
interface ChatApi {
    suspend fun oneTimeKeyCount(): Int
    suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>)
    suspend fun addOneTimeKeys(keys: List<PublicKey>)
    /** null when that user has not set up chat yet. */
    suspend fun bundle(uid: String): PreKeyBundle?
}

data class PublicKey(val id: Int, val key: String)
data class SignedKey(val id: Int, val key: String, val signature: String)

/** Hands an encrypted message to the socket; false when not connected (it stays queued). */
fun interface Outgoing {
    fun send(clientId: String, to: String, body: String): Boolean
}

/**
 * Chat on this phone: keeps the keys, encrypts what is sent, decrypts what arrives and stores
 * every message in the (encrypted) database. Messages typed while offline wait as Queued and
 * go out on the next [flush].
 */
class ChatEngine(private val db: LifeOsDatabase, private val api: ChatApi, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.chatDao()
    private val lock = Mutex()
    private val random = SecureRandom()

    companion object {
        const val ONE_TIME_BATCH = 50
        const val TOP_UP_BELOW = 20
        private val b64 = Base64.getEncoder()
        private val unb64 = Base64.getDecoder()
        fun enc(b: ByteArray): String = b64.encodeToString(b)
        fun dec(s: String): ByteArray = unb64.decode(s)
    }

    /** Creates this phone's keys on first use, publishes them, and tops up one-time prekeys. */
    suspend fun ensureKeys(): IdentityKeys = lock.withLock {
        var k = dao.keys() ?: run {
            val id = IdentityKeys.generate()
            val spk = X25519Pair.generate()
            ChatKeys(identity = id.serialize(), registrationId = random.nextInt(0x3fff) + 1, signedPreKeyId = 1, signedPreKeyPriv = spk.priv, signedPreKeyAtMillis = now(), nextOneTimeId = 1)
                .also { dao.saveKeys(it) }
        }
        val id = IdentityKeys.deserialize(k.identity)
        if (!k.published) {
            val spk = X25519Pair.fromPrivate(k.signedPreKeyPriv)
            val (keys, next) = newOneTimeKeys(k.nextOneTimeId, ONE_TIME_BATCH)
            api.putKeys(k.registrationId, enc(id.publicKey), SignedKey(k.signedPreKeyId, enc(spk.pub), enc(id.sign(spk.pub))), keys)
            k = k.copy(published = true, nextOneTimeId = next)
            dao.saveKeys(k)
        } else if (api.oneTimeKeyCount() < TOP_UP_BELOW) {
            val (keys, next) = newOneTimeKeys(k.nextOneTimeId, ONE_TIME_BATCH)
            api.addOneTimeKeys(keys)
            dao.saveKeys(k.copy(nextOneTimeId = next))
        }
        id
    }

    private suspend fun newOneTimeKeys(from: Int, n: Int): Pair<List<PublicKey>, Int> {
        val pairs = (from until from + n).map { it to X25519Pair.generate() }
        dao.addPreKeys(pairs.map { (i, p) -> ChatPreKey(i, p.priv) })
        return pairs.map { (i, p) -> PublicKey(i, enc(p.pub)) } to (from + n) % 0xffffff
    }

    /** Saves the message as Queued; [flush] sends it when connected. */
    suspend fun sendText(peer: String, text: String): ChatMessage {
        val m = ChatMessage(clientId = UUID.randomUUID().toString().replace("-", ""), peer = peer, fromMe = true, text = text.trim().take(ChatPayload.MAX_TEXT), status = MessageStatus.Queued.name, atMillis = now())
        dao.insertMessage(m)
        return m
    }

    /** Encrypts and hands over every queued message. Ones the socket cannot take stay queued. */
    suspend fun flush(out: Outgoing) = lock.withLock {
        val me = dao.keys()?.let { IdentityKeys.deserialize(it.identity) } ?: return@withLock
        for (m in dao.queued()) {
            val session = sessionFor(me, m.peer)
            if (session == null) { dao.setStatus(m.clientId, MessageStatus.Failed.name); continue }
            val wire = session.encrypt(ChatPayload.text(m.clientId, m.text, m.atMillis).encode())
            if (!out.send(m.clientId, m.peer, enc(wire))) break
            db.withTransaction {
                dao.saveSession(ChatSession(m.peer, session.serialize(), session.theirIdentity, now()))
                dao.markSending(m.clientId)
            }
        }
    }

    private suspend fun sessionFor(me: IdentityKeys, peer: String): Session? {
        dao.session(peer)?.let { return Session.deserialize(it.state) }
        val bundle = api.bundle(peer) ?: return null
        val s = try { Session.initiate(me, bundle) } catch (_: E2eException) { return null }
        noteIdentity(peer, bundle.identityKey)
        return s
    }

    /** Remembers [peer]'s identity key; a different one later adds a notice to the chat. */
    private suspend fun noteIdentity(peer: String, key: ByteArray) {
        val c = dao.contact(peer)
        when {
            c == null -> dao.saveContact(ChatContact(peer, peer, key, now()))
            c.identityKey == null -> dao.saveContact(c.copy(identityKey = key))
            !c.identityKey.contentEquals(key) -> {
                dao.saveContact(c.copy(identityKey = key))
                dao.insertMessage(ChatMessage(clientId = "key-" + now(), peer = peer, fromMe = false, kind = "notice", text = "security_changed", status = MessageStatus.Received.name, atMillis = now(), readAtMillis = now()))
            }
        }
    }

    /** The server took it ([MessageStatus.Sent]). */
    suspend fun onSent(clientId: String) = dao.setStatus(clientId, MessageStatus.Sent.name)

    /** Tries a failed message again. */
    suspend fun retry(clientId: String) = dao.setStatus(clientId, MessageStatus.Queued.name)

    /** The server refused it (e.g. no such user). */
    suspend fun onRejected(clientId: String) = dao.setStatus(clientId, MessageStatus.Failed.name)

    /** After a reconnect: anything handed to the old socket but not confirmed is sent again (same id, so no duplicates). */
    suspend fun reconnected() = dao.requeueSending()

    /**
     * Decrypts and stores a message from [from]. Returns true when the server copy can be
     * deleted (also for messages that can never be read, so they do not come back forever).
     */
    suspend fun receive(from: String, body: String): Boolean = lock.withLock {
        val keys = dao.keys() ?: return@withLock false
        val me = IdentityKeys.deserialize(keys.identity)
        val wire = runCatching { dec(body) }.getOrNull() ?: return@withLock true
        val existing = dao.session(from)?.let { Session.deserialize(it.state) }
        try {
            val (session, plain, usedOneTime) = if (PreKeyMessage.isPreKey(wire)) {
                val pm = PreKeyMessage.parse(wire)
                if (existing != null && existing.startedBy(pm)) Triple(existing, existing.decrypt(wire), null)
                else {
                    if (pm.signedPreKeyId != keys.signedPreKeyId) throw E2eException("old signed prekey")
                    val otk = if (pm.oneTimePreKeyId >= 0) dao.preKey(pm.oneTimePreKeyId)?.let { X25519Pair.fromPrivate(it.priv) } else null
                    val (s, p) = Session.respond(me, pm, X25519Pair.fromPrivate(keys.signedPreKeyPriv), otk)
                    Triple(s, p, if (pm.oneTimePreKeyId >= 0) pm.oneTimePreKeyId else null)
                }
            } else {
                val s = existing ?: throw E2eException("no session")
                Triple(s, s.decrypt(wire), null)
            }
            val payload = ChatPayload.decode(plain) ?: throw E2eException("unreadable content")
            noteIdentity(from, session.theirIdentity)
            db.withTransaction {
                dao.saveSession(ChatSession(from, session.serialize(), session.theirIdentity, now()))
                usedOneTime?.let { dao.deletePreKey(it) }
                if (payload.type == ChatPayload.TEXT) {
                    val at = payload.at.takeIf { it in 1..now() } ?: now()
                    dao.insertMessage(ChatMessage(clientId = payload.id, peer = from, fromMe = false, text = payload.text, status = MessageStatus.Received.name, atMillis = at))
                }
            }
        } catch (_: Exception) {
            if (dao.contact(from) == null) dao.saveContact(ChatContact(from, from, null, now()))
            dao.insertMessage(ChatMessage(clientId = "bad-" + now() + "-" + random.nextInt(), peer = from, fromMe = false, kind = "undecryptable", status = MessageStatus.Received.name, atMillis = now()))
        }
        true
    }
}
