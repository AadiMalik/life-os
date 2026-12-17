package com.lifeos.app.data.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

enum class ChatLink { NotSetUp, SignedOut, Connecting, Online, Offline }

/**
 * Keeps one WebSocket to the chat server while the app is open: says hello with the
 * Firebase ID token, sends queued messages, stores and acknowledges incoming ones, and
 * reconnects with back-off (2 s doubling to a minute) when the network drops.
 */
class ChatConnection(
    private val baseUrl: String,
    private val token: suspend () -> String?,
    private val engine: ChatEngine,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    /** Runs each time the server says ready (e.g. sending this phone's push token). */
    private val onReady: suspend () -> Unit = {},
) : ChatLine {
    /** When the socket last brought something in; [fetchNow] waits until it goes quiet. */
    @Volatile private var lastActivity = 0L
    private val _state = MutableStateFlow(if (baseUrl.isBlank()) ChatLink.NotSetUp else ChatLink.Offline)
    override val state: StateFlow<ChatLink> = _state

    private var socket: WebSocket? = null
    private var wanted = false
    private var retryJob: Job? = null
    private var backoffMs = 2_000L
    /** Incoming messages are handled one at a time, in order. */
    private val inbox = Mutex()

    private val out = Outgoing { clientId, to, body ->
        val ws = socket
        _state.value == ChatLink.Online && ws != null && ws.send(JSONObject().put("type", "send").put("id", clientId).put("to", to).put("body", body).toString())
    }

    /** Connect (app came to the foreground, or the user signed in). */
    override fun start() {
        if (baseUrl.isBlank()) return
        wanted = true
        if (socket == null) connect()
    }

    /** True while a call rings or is on: the app going to the background must not drop the line. */
    @Volatile override var holdOpen = false
        set(v) { field = v; if (v) start() }

    /** Sends a call signal now (not queued). */
    override suspend fun sendSignal(peer: String, signal: com.lifeos.app.domain.chat.CallSignal): Boolean = engine.sendSignal(peer, signal, out)

    /** Disconnect (app went to the background). */
    override fun stop() {
        if (holdOpen) return
        wanted = false
        retryJob?.cancel()
        socket?.close(1000, "bye")
        socket = null
        if (_state.value != ChatLink.NotSetUp) _state.value = ChatLink.Offline
    }

    /**
     * For a push wake-up while the app is closed: connect, wait until the waiting messages have
     * come in (the socket is quiet for 2 seconds) or [timeoutMs] passes. The caller disconnects.
     */
    override suspend fun fetchNow(timeoutMs: Long) {
        if (baseUrl.isBlank()) return
        start()
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            val s = state.first { it == ChatLink.Online || it == ChatLink.SignedOut }
            if (s != ChatLink.Online) return@withTimeoutOrNull
            while (System.currentTimeMillis() - lastActivity < 2_000) delay(250)
        }
    }

    /** Something was queued: send it now if connected. */
    override fun kick() { if (_state.value == ChatLink.Online) scope.launch { engine.flush(out) } }

    private fun connect() {
        retryJob?.cancel()
        _state.value = ChatLink.Connecting
        scope.launch {
            val t = token()
            if (t == null) { _state.value = ChatLink.SignedOut; return@launch }
            try { engine.ensureKeys() } catch (_: Exception) { retry(); return@launch }
            val url = baseUrl.replaceFirst("http", "ws") + "/v1/ws"
            socket = http.newWebSocket(Request.Builder().url(url).build(), Listener(t))
        }
    }

    private fun retry() {
        socket = null
        if (!wanted) return
        _state.value = ChatLink.Offline
        retryJob = scope.launch {
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(60_000)
            if (wanted && socket == null) connect()
        }
    }

    private inner class Listener(private val token: String) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(JSONObject().put("type", "hello").put("token", token).toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val m = runCatching { JSONObject(text) }.getOrNull() ?: return
            scope.launch {
                when (m.optString("type")) {
                    "ready" -> {
                        backoffMs = 2_000L
                        lastActivity = System.currentTimeMillis()
                        _state.value = ChatLink.Online
                        engine.reconnected()
                        engine.flush(out)
                        lastActivity = System.currentTimeMillis()
                        runCatching { onReady() }
                        engine.autoDownload()
                    }
                    "msg" -> inbox.withLock {
                        lastActivity = System.currentTimeMillis()
                        if (engine.receive(m.getString("from"), m.getString("body"))) {
                            webSocket.send(JSONObject().put("type", "ack").put("ids", JSONArray(listOf(m.getString("id")))).toString())
                        }
                        // A message can queue replies of its own (asking to resend, or sending again what they missed).
                        scope.launch { engine.flush(out); engine.autoDownload() }
                    }
                    "sent" -> engine.onSent(m.getString("id"))
                    "error" -> m.optString("id").takeIf { it.isNotEmpty() }?.let { engine.onRejected(it) }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (socket === webSocket) { if (code == 4003) { socket = null; _state.value = ChatLink.SignedOut } else retry() }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (socket === webSocket) retry()
        }
    }
}
