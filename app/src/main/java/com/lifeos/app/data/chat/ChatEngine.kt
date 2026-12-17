package com.lifeos.app.data.chat

import androidx.room.withTransaction
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.ChatDelivery
import com.lifeos.app.data.db.ChatGroup
import com.lifeos.app.domain.chat.GroupRef
import com.lifeos.app.data.db.ChatKeys
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.ChatPreKey
import com.lifeos.app.data.db.ChatSession
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.chat.MediaCrypto
import com.lifeos.app.domain.chat.MediaRef
import com.lifeos.app.domain.chat.MediaType
import java.io.IOException
import com.lifeos.app.domain.chat.ChatPayload
import com.lifeos.app.domain.chat.E2eException
import com.lifeos.app.domain.chat.IdentityKeys
import com.lifeos.app.domain.chat.MessageStatus
import com.lifeos.app.domain.chat.PreKeyBundle
import com.lifeos.app.domain.chat.PreKeyMessage
import com.lifeos.app.domain.chat.Session
import com.lifeos.app.domain.chat.X25519Pair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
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
    /** Stores sealed file bytes for 7 days; returns their id. */
    suspend fun uploadMedia(sealed: ByteArray): String
    /** The sealed bytes, or null once the server has deleted them. */
    suspend fun downloadMedia(id: String): ByteArray?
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
class ChatEngine(
    private val db: LifeOsDatabase,
    private val api: ChatApi,
    /** Chat files on this phone (sealed like medical records). */
    private val files: RecordFiles,
    /** This user's id (needed for groups: they list every member, this user included). */
    private val myUid: () -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.chatDao()
    private val lock = Mutex()
    /** Every newly received message (text or file), for notifications. */
    val incoming = kotlinx.coroutines.flow.MutableSharedFlow<ChatMessage>(extraBufferCapacity = 64)
    /** Call signals as they arrive (from, signal, the sender's clock). */
    val callSignals = kotlinx.coroutines.flow.MutableSharedFlow<Triple<String, com.lifeos.app.domain.chat.CallSignal, Long>>(extraBufferCapacity = 16)
    private val random = SecureRandom()

    companion object {
        const val ONE_TIME_BATCH = 50
        const val TOP_UP_BELOW = 20
        /** The server takes 25 MB a file; sealing adds 28 bytes. */
        const val MAX_MEDIA_BYTES = 24L * 1024 * 1024
        /** Photos and voice notes up to this size are fetched as soon as they arrive. */
        const val AUTO_DOWNLOAD_BYTES = 8L * 1024 * 1024
        private val b64 = Base64.getEncoder()
        private val unb64 = Base64.getDecoder()
        fun enc(b: ByteArray): String = b64.encodeToString(b)
        fun dec(s: String): ByteArray = unb64.decode(s)
        /** The group id when [peer] is a group thread ("g:" + id). */
        fun groupId(peer: String): String? = if (peer.startsWith("g:")) peer.substring(2) else null
        fun groupPeer(id: String) = "g:$id"
        /** Group changes shown as notices in the thread. */
        val GROUP_EVENTS = setOf("group_created", "group_renamed", "group_added", "group_left")
        /** Own notice in a 1:1 chat: this phone asked the other one to send again (and is sent as [ChatPayload.RESEND]). */
        const val RESEND_ASKED = "resend_asked"
        /** At most one ask per person in this time, so two phones can never loop. */
        const val RESEND_GAP_MS = 10 * 60_000L
        /** Messages older than this are not sent again. */
        const val RESEND_MAX_AGE_MS = 7 * 24 * 3_600_000L
        private fun newId() = UUID.randomUUID().toString().replace("-", "")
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
    /** Queues a text; a fixed [id] makes sending the same thing twice a no-op. */
    suspend fun sendText(peer: String, text: String, id: String = newId()): ChatMessage {
        val m = ChatMessage(clientId = id, peer = peer, fromMe = true, text = text.trim().take(ChatPayload.MAX_TEXT), status = MessageStatus.Queued.name, atMillis = now())
        return queue(m)
    }

    /**
     * Sends a call signal now, encrypted like a message but not stored. False when it could not
     * go out (offline, or that person has not set up chat).
     */
    suspend fun sendSignal(peer: String, signal: com.lifeos.app.domain.chat.CallSignal, out: Outgoing): Boolean = lock.withLock {
        val me = dao.keys()?.let { IdentityKeys.deserialize(it.identity) } ?: return@withLock false
        val session = try { sessionFor(me, peer) } catch (_: IOException) { null } ?: return@withLock false
        val id = newId()
        val wire = session.encrypt(ChatPayload(ChatPayload.CALL, id, signal.encode(), now()).encode())
        if (!out.send(id, peer, enc(wire))) return@withLock false
        dao.saveSession(ChatSession(peer, session.serialize(), session.theirIdentity, now()))
        true
    }

    /** A call's line in the chat ("Missed video call", "Voice call · 2:05"). */
    suspend fun logCall(peer: String, callId: String, fromMe: Boolean, text: String) {
        if (dao.contact(peer) == null) dao.saveContact(ChatContact(peer, peer, null, now()))
        dao.insertMessage(ChatMessage(clientId = "call-$callId", peer = peer, fromMe = fromMe, kind = "call", text = text, status = MessageStatus.Received.name, atMillis = now(), readAtMillis = if (fromMe) now() else null))
    }

    /** Stores a message to send; in a group, also one delivery per other member. */
    private suspend fun queue(m: ChatMessage, members: List<String>? = null): ChatMessage {
        db.withTransaction {
            dao.insertMessage(m)
            groupId(m.peer)?.let { gid ->
                val me = myUid()
                val list = (members ?: dao.group(gid)?.takeIf { !it.left }?.memberList().orEmpty()).filter { it != me }
                dao.addDeliveries(list.mapIndexed { i, u -> ChatDelivery(m.clientId + "_" + i, m.clientId, u, MessageStatus.Queued.name) })
            }
        }
        return m
    }

    private fun groupNotice(gid: String, event: String) =
        ChatMessage(clientId = newId(), peer = groupPeer(gid), fromMe = true, kind = "notice", text = event, status = MessageStatus.Queued.name, atMillis = now())

    /** Starts a group with these people (up to [ChatPayload.MAX_GROUP] in all); returns its thread id. */
    suspend fun createGroup(name: String, members: List<String>): String {
        val me = myUid() ?: throw IOException("not signed in")
        val id = newId()
        val all = (listOf(me) + members).distinct().take(ChatPayload.MAX_GROUP)
        dao.saveGroup(ChatGroup(id, name.trim().take(60).ifBlank { "Group" }, all.joinToString(","), now()))
        queue(groupNotice(id, "group_created"))
        return groupPeer(id)
    }

    suspend fun renameGroup(id: String, name: String) {
        val g = dao.group(id)?.takeIf { !it.left } ?: return
        dao.saveGroup(g.copy(name = name.trim().take(60).ifBlank { g.name }))
        queue(groupNotice(id, "group_renamed"))
    }

    suspend fun addToGroup(id: String, uids: List<String>) {
        val g = dao.group(id)?.takeIf { !it.left } ?: return
        dao.saveGroup(g.copy(members = (g.memberList() + uids).distinct().take(ChatPayload.MAX_GROUP).joinToString(",")))
        queue(groupNotice(id, "group_added"))
    }

    /** Tells everyone, then stops being a member (the old messages stay on this phone). */
    suspend fun leaveGroup(id: String) {
        val g = dao.group(id)?.takeIf { !it.left } ?: return
        val me = myUid()
        queue(groupNotice(id, "group_left"), g.memberList())
        dao.saveGroup(g.copy(members = g.memberList().filter { it != me }.joinToString(","), left = true))
    }

    /** Keeps a copy of the file on this phone and queues it; [flush] uploads and sends it. */
    suspend fun sendMedia(peer: String, type: MediaType, bytes: ByteArray, mime: String, name: String = "", durationMs: Long = 0, caption: String = ""): ChatMessage {
        if (bytes.isEmpty() || bytes.size > MAX_MEDIA_BYTES) throw IOException("file too large")
        val local = files.save(bytes, mime)
        val m = ChatMessage(
            clientId = UUID.randomUUID().toString().replace("-", ""), peer = peer, fromMe = true, text = caption.trim().take(ChatPayload.MAX_TEXT),
            status = MessageStatus.Queued.name, atMillis = now(), mediaType = type.name, mime = mime, fileName = name.take(200),
            size = bytes.size.toLong(), durationMs = durationMs.takeIf { it > 0 }, localFile = local,
        )
        return queue(m)
    }

    /** Uploads a queued file once (sealed with its own key). Null: try again later; throws [ChatHttpException] when refused. */
    private suspend fun uploaded(m: ChatMessage): MediaRef? {
        val type = MediaType.fromName(m.mediaType) ?: return null
        val (id, key) = if (m.mediaId != null && m.mediaKey != null) m.mediaId to m.mediaKey else {
            val local = m.localFile ?: throw ChatHttpException(400, "file missing")
            val sealed = MediaCrypto.seal(withContext(Dispatchers.IO) { files.read(local) })
            val id = try { api.uploadMedia(sealed.bytes) } catch (e: ChatHttpException) { throw e } catch (_: IOException) { return null }
            dao.setUploaded(m.clientId, id, sealed.key)
            id to sealed.key
        }
        return MediaRef(type, id, key, m.mime ?: "application/octet-stream", m.fileName.orEmpty(), m.size ?: 0, m.durationMs ?: 0)
    }

    /** Encrypts and hands over every queued message. Ones the socket cannot take stay queued. */
    suspend fun flush(out: Outgoing) = lock.withLock {
        val me = dao.keys()?.let { IdentityKeys.deserialize(it.identity) } ?: return@withLock
        for (m in dao.queued()) {
            val gid = groupId(m.peer)
            val payload = when {
                m.kind == "notice" && m.text == RESEND_ASKED ->
                    ChatPayload(ChatPayload.RESEND, m.clientId, (dao.lastReadableFrom(m.peer) ?: 0).coerceAtMost(m.atMillis).toString(), m.atMillis)
                m.kind == "notice" -> ChatPayload(ChatPayload.GROUP, m.clientId, m.text, m.atMillis)
                m.mediaType == null -> ChatPayload.text(m.clientId, m.text, m.atMillis)
                else -> {
                    val ref = try { uploaded(m) } catch (_: ChatHttpException) { dao.setStatus(m.clientId, MessageStatus.Failed.name); continue } ?: break
                    ChatPayload.media(m.clientId, m.text, m.atMillis, ref)
                }
            }
            if (gid == null) {
                val session = sessionFor(me, m.peer)
                if (session == null) { dao.setStatus(m.clientId, MessageStatus.Failed.name); continue }
                val wire = session.encrypt(payload.encode())
                if (!out.send(m.clientId, m.peer, enc(wire))) break
                db.withTransaction {
                    dao.saveSession(ChatSession(m.peer, session.serialize(), session.theirIdentity, now()))
                    dao.markSending(m.clientId)
                }
            } else {
                val g = dao.group(gid) ?: run { dao.setStatus(m.clientId, MessageStatus.Failed.name); null } ?: continue
                val inGroup = payload.copy(group = GroupRef(g.id, g.name, g.memberList()))
                var stopped = false
                for (d in dao.deliveries(m.clientId).filter { it.status == MessageStatus.Queued.name }) {
                    val session = sessionFor(me, d.member)
                    if (session == null) { dao.setDelivery(d.serverId, MessageStatus.Failed.name); continue }
                    val wire = session.encrypt(inGroup.encode())
                    if (!out.send(d.serverId, d.member, enc(wire))) { stopped = true; break }
                    db.withTransaction {
                        dao.saveSession(ChatSession(d.member, session.serialize(), session.theirIdentity, now()))
                        dao.setDelivery(d.serverId, MessageStatus.Sending.name)
                    }
                }
                if (stopped) break
                settle(m.clientId)
            }
        }
    }

    /** A group message's status from its deliveries: sent once every copy is handled. */
    private suspend fun settle(clientId: String) {
        val ds = dao.deliveries(clientId).map { it.status }
        if (ds.any { it == MessageStatus.Queued.name }) return
        val status = when {
            ds.any { it == MessageStatus.Sending.name } -> MessageStatus.Sending
            ds.any { it == MessageStatus.Sent.name } -> MessageStatus.Sent
            else -> MessageStatus.Failed
        }
        dao.setStatus(clientId, status.name)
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

    /** The server took it ([MessageStatus.Sent]); [id] is a message's or a group delivery's. */
    suspend fun onSent(id: String) = delivered(id, MessageStatus.Sent)

    /** The server refused it (e.g. no such user). */
    suspend fun onRejected(id: String) = delivered(id, MessageStatus.Failed)

    private suspend fun delivered(id: String, status: MessageStatus) = lock.withLock {
        val d = dao.delivery(id)
        if (d == null) dao.setStatus(id, status.name)
        else { dao.setDelivery(id, status.name); settle(d.clientId) }
    }

    /** Tries a failed message again (in a group, only the copies that failed). */
    suspend fun retry(clientId: String) = db.withTransaction {
        dao.retryDeliveries(clientId)
        dao.setStatus(clientId, MessageStatus.Queued.name)
    }

    /** After a reconnect: anything handed to the old socket but not confirmed is sent again (same id, so no duplicates). */
    suspend fun reconnected() = db.withTransaction { dao.requeueSending(); dao.requeueDeliveries() }

    /**
     * Where a received message belongs: the sender's own thread, or a group's when the sender
     * is a member. Null: drop it (a group this user is not in, or a sender who is not a member).
     */
    private suspend fun threadFor(from: String, g: GroupRef?): String? {
        if (g == null) return from
        val me = myUid() ?: return null
        val known = dao.group(g.id)
        when {
            known == null -> {
                if (from !in g.members || me !in g.members) return null
                dao.saveGroup(ChatGroup(g.id, g.name.ifBlank { "Group" }, g.members.joinToString(","), now()))
            }
            from in known.memberList() -> dao.saveGroup(known.copy(name = g.name.ifBlank { known.name }, members = g.members.joinToString(","), left = me !in g.members))
            else -> return null
        }
        for (u in g.members) if (u != me && dao.contact(u) == null) dao.saveContact(ChatContact(u, u, null, now()))
        return groupPeer(g.id)
    }

    /**
     * Decrypts and stores a message from [from]. Returns true when the server copy can be
     * deleted (also for messages that can never be read, so they do not come back forever).
     */
    suspend fun receive(from: String, body: String): Boolean = lock.withLock {
        val keys = dao.keys() ?: return@withLock false
        val me = IdentityKeys.deserialize(keys.identity)
        val wire = runCatching { dec(body) }.getOrNull() ?: return@withLock true
        val existing = dao.session(from)?.let { Session.deserialize(it.state) }
        var opened = false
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
            opened = true
            val payload = ChatPayload.decode(plain) ?: throw E2eException("unreadable content")
            var fresh: ChatMessage? = null
            noteIdentity(from, session.theirIdentity)
            db.withTransaction {
                dao.saveSession(ChatSession(from, session.serialize(), session.theirIdentity, now()))
                usedOneTime?.let { dao.deletePreKey(it) }
                val at = payload.at.takeIf { it in 1..now() } ?: now()
                val media = payload.media
                val thread = threadFor(from, payload.group) ?: return@withTransaction
                val sender = if (payload.group != null) from else null
                if (payload.type == ChatPayload.CALL) {
                    if (payload.group == null) com.lifeos.app.domain.chat.CallSignal.decode(payload.text)?.let { callSignals.tryEmit(Triple(from, it, payload.at)) }
                } else if (payload.type == ChatPayload.RESEND && payload.group == null) {
                    val since = maxOf(payload.text.toLongOrNull() ?: 0, now() - RESEND_MAX_AGE_MS)
                    dao.requeueSentTo(from, since)
                    dao.requeueDeliveriesTo(from, since)
                    dao.queueMessagesWithDeliveriesTo(from)
                } else if (payload.type == ChatPayload.TEXT) {
                    val m = ChatMessage(clientId = payload.id, peer = thread, fromMe = false, text = payload.text, status = MessageStatus.Received.name, atMillis = at, sender = sender)
                    if (dao.insertMessage(m) > 0) fresh = m
                } else if (payload.type == ChatPayload.GROUP && sender != null && payload.text in GROUP_EVENTS) {
                    dao.insertMessage(ChatMessage(clientId = payload.id, peer = thread, fromMe = false, kind = "notice", text = payload.text, status = MessageStatus.Received.name, atMillis = at, readAtMillis = at, sender = sender))
                } else if (payload.type == ChatPayload.MEDIA && media != null) {
                    val m = (
                        ChatMessage(
                            clientId = payload.id, peer = thread, fromMe = false, text = payload.text, status = MessageStatus.Received.name, atMillis = at, sender = sender,
                            mediaType = media.type.name, mediaId = media.id, mediaKey = media.key, mime = media.mime, fileName = media.name,
                            size = media.size, durationMs = media.durationMs.takeIf { it > 0 },
                        )
                    )
                    if (dao.insertMessage(m) > 0) fresh = m
                }
            }
            fresh?.let { incoming.tryEmit(it) }
        } catch (_: Exception) {
            if (dao.contact(from) == null) dao.saveContact(ChatContact(from, from, null, now()))
            dao.insertMessage(ChatMessage(clientId = "bad-" + now() + "-" + random.nextInt(), peer = from, fromMe = false, kind = "undecryptable", status = MessageStatus.Received.name, atMillis = now()))
            if (!opened) askToResend(from)
        }
        true
    }

    /**
     * [from]'s message could not be opened: usually this phone was reinstalled (or restored) and
     * lost the session they still use. Start a new one and ask them to send again what was missed.
     */
    private suspend fun askToResend(from: String) {
        val last = dao.lastOwnNoticeAt(from, RESEND_ASKED)
        if (last != null && now() - last < RESEND_GAP_MS) return
        db.withTransaction {
            dao.deleteSession(from)
            dao.insertMessage(ChatMessage(clientId = newId(), peer = from, fromMe = true, kind = "notice", text = RESEND_ASKED, status = MessageStatus.Queued.name, atMillis = now(), readAtMillis = now()))
        }
    }

    /**
     * Fetches and opens a received file, keeping it (sealed) on this phone.
     * Returns false when it could not be fetched now (no internet); a file the server already
     * deleted is marked gone.
     */
    suspend fun download(messageId: Long): Boolean {
        val m = dao.message(messageId) ?: return false
        if (m.localFile != null) return true
        val id = m.mediaId ?: return false
        val key = m.mediaKey ?: return false
        val sealed = try { api.downloadMedia(id) } catch (_: IOException) { return false }
        if (sealed == null) { dao.setMediaGone(m.id); return false }
        val plain = try { MediaCrypto.open(sealed, key) } catch (_: E2eException) { dao.setMediaGone(m.id); return false }
        val name = withContext(Dispatchers.IO) { files.save(plain, m.mime ?: "application/octet-stream") }
        dao.setLocalFile(m.id, name)
        return true
    }

    /** Fetches new photos and voice notes (bigger files and videos wait for a tap). */
    suspend fun autoDownload() {
        for (m in dao.autoDownloads(AUTO_DOWNLOAD_BYTES)) if (!download(m.id) && dao.message(m.id)?.mediaGone != true) break
    }

    /** The opened file, for showing or playing. */
    suspend fun fileBytes(m: ChatMessage): ByteArray? = m.localFile?.let { f -> withContext(Dispatchers.IO) { runCatching { files.read(f) }.getOrNull() } }
}
