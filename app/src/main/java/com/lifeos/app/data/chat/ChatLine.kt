package com.lifeos.app.data.chat

import kotlinx.coroutines.flow.StateFlow

/**
 * The live link for chat: either the socket to the Life OS chat server ([ChatConnection]) or,
 * when no server is set, Firebase Firestore ([FirestoreChatConnection]). Messages are
 * end-to-end encrypted on the phone either way; the link only carries sealed bytes.
 */
interface ChatLine {
    val state: StateFlow<ChatLink>
    /** Connect (app came to the foreground, or the user signed in). */
    fun start()
    /** Disconnect (app went to the background), unless [holdOpen]. */
    fun stop()
    /** Something was queued: send it now if connected. */
    fun kick()
    /** True while a call rings or is on. */
    var holdOpen: Boolean
    /** Sends a call signal now (not queued). */
    suspend fun sendSignal(peer: String, signal: com.lifeos.app.domain.chat.CallSignal): Boolean
    /** Connect, wait until what was waiting has come in (or [timeoutMs]); the caller disconnects. */
    suspend fun fetchNow(timeoutMs: Long = 20_000)
}

/** Everything chat needs from the other side: keys, people, files, call servers. */
interface ChatBackend : ChatApi, ChatPeople {
    suspend fun iceServers(): List<com.lifeos.app.data.call.IceServer>
    suspend fun setPushToken(token: String)
}
