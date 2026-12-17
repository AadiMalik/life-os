package com.lifeos.app.data.chat

import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.lifeos.app.data.auth.AuthUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * The chat link over Firestore: listens to this user's inbox while the app is open, stores and
 * deletes each message in order, and writes outgoing sealed messages into the other person's
 * inbox. Firestore reconnects by itself; [state] follows whether the data is live.
 */
class FirestoreChatConnection(
    /** null when Firebase is not set up in this build. */
    private val fs: () -> FirebaseFirestore?,
    private val api: FirestoreChatApi,
    private val me: () -> AuthUser?,
    private val engine: ChatEngine,
    private val scope: CoroutineScope,
) : ChatLine {
    private val _state = MutableStateFlow(if (fs() == null) ChatLink.NotSetUp else ChatLink.Offline)
    override val state: StateFlow<ChatLink> = _state

    @Volatile private var lastActivity = 0L
    @Volatile private var wanted = false
    private var listener: ListenerRegistration? = null
    private var starting: Job? = null
    private var backoffMs = 2_000L
    /** Inbox documents in arrival order; one consumer stores them one at a time. */
    private val arrivals = Channel<Pair<String, com.google.firebase.firestore.DocumentSnapshot>>(Channel.UNLIMITED)
    /** Ids already stored in this run (Firestore can report a document again after a reconnect). */
    private val handled = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    init {
        scope.launch {
            for ((_, doc) in arrivals) {
                if (!handled.add(doc.id)) continue
                if (handled.size > 2_000) synchronized(handled) { handled.iterator().let { it.next(); it.remove() } }
                lastActivity = System.currentTimeMillis()
                val from = doc.getString("from")
                val body = doc.getString("body")
                val stored = if (from == null || body == null) true else runCatching { engine.receive(from, body) }.getOrDefault(false)
                if (stored) runCatching { doc.reference.delete().await() } else handled.remove(doc.id)
                lastActivity = System.currentTimeMillis()
                runCatching { engine.flush(out); engine.autoDownload() }
            }
        }
    }

    private val out = Outgoing { clientId, to, body ->
        val uid = me()?.uid
        if (_state.value != ChatLink.Online || uid == null || fs() == null) false
        else {
            api.send(uid, to, clientId, body)
                .addOnSuccessListener { scope.launch { engine.onSent(clientId) } }
                .addOnFailureListener { e ->
                    // Refused (no such user): failed. Anything else stays "sending" and goes again after a reconnect.
                    if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) scope.launch { engine.onRejected(clientId) }
                }
            true
        }
    }

    override fun start() {
        if (fs() == null) return
        wanted = true
        if (listener == null && starting?.isActive != true) connect()
    }

    @Volatile override var holdOpen = false
        set(v) { field = v; if (v) start() }

    override suspend fun sendSignal(peer: String, signal: com.lifeos.app.domain.chat.CallSignal): Boolean = engine.sendSignal(peer, signal, out)

    override fun stop() {
        if (holdOpen) return
        wanted = false
        starting?.cancel()
        listener?.remove()
        listener = null
        if (_state.value != ChatLink.NotSetUp) _state.value = ChatLink.Offline
    }

    override suspend fun fetchNow(timeoutMs: Long) {
        if (fs() == null) return
        start()
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            val s = state.first { it == ChatLink.Online || it == ChatLink.SignedOut }
            if (s != ChatLink.Online) return@withTimeoutOrNull
            lastActivity = System.currentTimeMillis()
            while (System.currentTimeMillis() - lastActivity < 2_000) delay(250)
        }
    }

    override fun kick() { if (_state.value == ChatLink.Online) scope.launch { engine.flush(out) } }

    private fun connect() {
        val f = fs() ?: return
        _state.value = ChatLink.Connecting
        starting = scope.launch {
            val user = me()
            if (user == null) { _state.value = ChatLink.SignedOut; return@launch }
            try {
                engine.ensureKeys()
                api.publishProfile(user)
            } catch (e: Exception) {
                _state.value = ChatLink.Offline
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(60_000)
                if (wanted && listener == null) connect()
                return@launch
            }
            backoffMs = 2_000L
            if (!wanted) { _state.value = ChatLink.Offline; return@launch }
            listener = f.collection(FirestoreChatApi.INBOX).document(user.uid).collection(FirestoreChatApi.MSGS)
                .orderBy("at", Query.Direction.ASCENDING)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                    if (err != null) {
                        listener?.remove(); listener = null
                        _state.value = if (me() == null) ChatLink.SignedOut else ChatLink.Offline
                        if (wanted && me() != null) scope.launch { delay(5_000); if (wanted && listener == null) connect() }
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    if (snap.metadata.isFromCache) {
                        if (_state.value == ChatLink.Online) _state.value = ChatLink.Offline
                    } else if (_state.value != ChatLink.Online) {
                        _state.value = ChatLink.Online
                        lastActivity = System.currentTimeMillis()
                        scope.launch { runCatching { engine.reconnected(); engine.flush(out); engine.autoDownload() } }
                    }
                    for (ch in snap.documentChanges) {
                        if (ch.type == DocumentChange.Type.ADDED && !ch.document.metadata.hasPendingWrites()) arrivals.trySend(ch.document.id to ch.document)
                    }
                }
        }
    }
}
