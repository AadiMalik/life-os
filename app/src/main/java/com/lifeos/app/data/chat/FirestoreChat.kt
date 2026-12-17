package com.lifeos.app.data.chat

import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.lifeos.app.data.auth.AuthUser
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.MediaParts
import com.lifeos.app.domain.chat.PreKeyBundle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Chat without a server of our own: Firebase Firestore (free Spark plan) carries the sealed
 * messages, public keys and sealed files. Who may read and write what is in `firestore.rules`
 * (docs/CHAT-FIREBASE.md). Nothing readable leaves the phone: message bodies and files are
 * end-to-end encrypted before they are written.
 *
 * - `users/{uid}`: name and public keys; `users/{uid}/otk/{id}`: one-time prekeys (taken once).
 * - `directory/{sha256(email)}`: uid and name, only for verified emails.
 * - `inbox/{uid}/msgs/{id}`: sealed messages waiting for that user; deleted once stored.
 * - `media/{id}` and `media/{id}/parts/{n}`: a sealed file in parts of 900 kB.
 */
class FirestoreChatApi(
    private val fs: () -> FirebaseFirestore,
    private val uid: () -> String?,
    private val now: () -> Long = System::currentTimeMillis,
) : ChatBackend {
    companion object {
        const val USERS = "users"
        const val OTK = "otk"
        const val DIRECTORY = "directory"
        const val INBOX = "inbox"
        const val MSGS = "msgs"
        const val MEDIA = "media"
        const val PARTS = "parts"
        /** Messages and files are kept this long at most (a TTL policy on `expireAt` deletes them). */
        const val KEEP_MS = 7L * 24 * 3_600_000
    }

    private fun me() = uid() ?: throw ChatHttpException(401, "not signed in")
    private fun userDoc(u: String) = fs().collection(USERS).document(u)
    fun expireAt() = Timestamp(Date(now() + KEEP_MS))

    override suspend fun oneTimeKeyCount(): Int =
        userDoc(me()).collection(OTK).count().get(AggregateSource.SERVER).await().count.toInt()

    override suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>) {
        val ref = userDoc(me())
        // New keys replace the old ones: one-time keys made for the old identity are useless.
        ref.collection(OTK).get().await().documents.chunked(400).forEach { docs ->
            fs().batch().also { b -> docs.forEach { b.delete(it.reference) } }.commit().await()
        }
        ref.set(
            mapOf(
                "registrationId" to registrationId, "identityKey" to identityKey,
                "signedPreKey" to mapOf("id" to signedPreKey.id, "key" to signedPreKey.key, "signature" to signedPreKey.signature),
                "keysAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
        addOneTimeKeys(oneTime)
    }

    override suspend fun addOneTimeKeys(keys: List<PublicKey>) {
        val col = userDoc(me()).collection(OTK)
        keys.chunked(400).forEach { part ->
            fs().batch().also { b -> part.forEach { k -> b.set(col.document(k.id.toString()), mapOf("key" to k.key)) } }.commit().await()
        }
    }

    override suspend fun bundle(uid: String): PreKeyBundle? {
        val d = userDoc(uid).get().await()
        val identity = d.getString("identityKey") ?: return null
        @Suppress("UNCHECKED_CAST")
        val spk = d.get("signedPreKey") as? Map<String, Any?> ?: return null
        val (otkId, otk) = claimOneTimeKey(uid) ?: (null to null)
        return PreKeyBundle(
            (d.getLong("registrationId") ?: return null).toInt(), ChatEngine.dec(identity),
            (spk["id"] as Number).toInt(), ChatEngine.dec(spk["key"] as String), ChatEngine.dec(spk["signature"] as String),
            otkId, otk?.let(ChatEngine::dec),
        )
    }

    /** Takes one of [uid]'s one-time keys so no one else uses it; none left is fine (the signed key is used). */
    private suspend fun claimOneTimeKey(uid: String): Pair<Int, String>? {
        repeat(3) {
            val doc = userDoc(uid).collection(OTK).limit(1).get().await().documents.firstOrNull() ?: return null
            val key = fs().runTransaction { t ->
                val s = t.get(doc.reference)
                if (!s.exists()) null else { t.delete(doc.reference); s.getString("key") }
            }.await()
            if (key != null) return doc.id.toInt() to key
        }
        return null
    }

    override suspend fun user(uid: String): ChatUser? {
        val d = userDoc(uid).get().await()
        return if (d.exists()) ChatUser(uid, d.getString("name").orEmpty()) else null
    }

    /** One read per hash (the rules allow no listing), 20 at a time. */
    override suspend fun matchEmails(hashes: List<String>): List<Pair<String, ChatUser>> = coroutineScope {
        hashes.chunked(20).flatMap { chunk ->
            chunk.map { h ->
                async {
                    runCatching { fs().collection(DIRECTORY).document(h).get().await() }.getOrNull()
                        ?.takeIf(DocumentSnapshot::exists)
                        ?.let { d -> d.getString("uid")?.let { h to ChatUser(it, d.getString("name").orEmpty()) } }
                }
            }.awaitAll().filterNotNull()
        }
    }

    override suspend fun uploadMedia(sealed: ByteArray): String {
        val owner = me()
        if (sealed.size > ChatEngine.MAX_MEDIA_BYTES + 64) throw ChatHttpException(413, "file too large")
        val id = MediaParts.newId()
        val ref = fs().collection(MEDIA).document(id)
        val parts = MediaParts.split(sealed)
        val expire = expireAt()
        parts.forEachIndexed { i, p ->
            ref.collection(PARTS).document(i.toString()).set(mapOf("owner" to owner, "data" to Blob.fromBytes(p), "expireAt" to expire)).await()
        }
        // The header last: a reader that finds it finds every part.
        ref.set(mapOf("owner" to owner, "parts" to parts.size, "size" to sealed.size, "expireAt" to expire)).await()
        return id
    }

    override suspend fun downloadMedia(id: String): ByteArray? {
        val ref = fs().collection(MEDIA).document(id)
        val head = ref.get().await()
        if (!head.exists()) return null
        val n = head.getLong("parts")?.toInt() ?: return null
        val size = head.getLong("size")?.toInt() ?: return null
        val parts = (0 until n).map { i -> ref.collection(PARTS).document(i.toString()).get().await().getBlob("data")?.toBytes() ?: return null }
        return MediaParts.join(parts, size)
    }

    /** No TURN relay without a server; public STUN works on most networks. */
    override suspend fun iceServers() = HttpChatApi.PUBLIC_STUN

    /** No server to send pushes; the phone checks its inbox now and then instead (ChatCheckWorker). */
    override suspend fun setPushToken(token: String) = Unit

    /** Name for others, and (for a verified email) the entry that lets friends find this user. */
    suspend fun publishProfile(u: AuthUser) {
        val name = u.name.orEmpty().trim().take(80)
        userDoc(u.uid).set(mapOf("name" to name, "seenAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
        val email = u.email
        if (u.emailVerified && email != null && ChatText.isEmail(email)) {
            runCatching { fs().collection(DIRECTORY).document(ChatText.emailHash(email)).set(mapOf("uid" to u.uid, "name" to name)).await() }
        }
    }

    /** Sends one sealed message into [to]'s inbox. */
    fun send(from: String, to: String, id: String, body: String) =
        fs().collection(INBOX).document(to).collection(MSGS).document(id)
            .set(mapOf("from" to from, "body" to body, "at" to FieldValue.serverTimestamp(), "expireAt" to expireAt()))

    /** Deletes everything of this user in Firestore (account deletion). Safe to repeat. */
    suspend fun deleteAll(email: String?) {
        val u = me()
        suspend fun deleteDocs(docs: List<DocumentSnapshot>) = docs.chunked(400).forEach { part ->
            fs().batch().also { b -> part.forEach { b.delete(it.reference) } }.commit().await()
        }
        deleteDocs(userDoc(u).collection(OTK).get().await().documents)
        deleteDocs(fs().collection(INBOX).document(u).collection(MSGS).get().await().documents)
        for (m in fs().collection(MEDIA).whereEqualTo("owner", u).get().await().documents) {
            deleteDocs(m.reference.collection(PARTS).whereEqualTo("owner", u).get().await().documents)
            m.reference.delete().await()
        }
        if (email != null && ChatText.isEmail(email)) {
            try { fs().collection(DIRECTORY).document(ChatText.emailHash(email)).delete().await() }
            catch (e: FirebaseFirestoreException) { if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED && e.code != FirebaseFirestoreException.Code.NOT_FOUND) throw e }
        }
        userDoc(u).delete().await()
    }
}
