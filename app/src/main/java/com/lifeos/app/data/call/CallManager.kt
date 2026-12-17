package com.lifeos.app.data.call

import com.lifeos.app.domain.chat.CallAction
import com.lifeos.app.domain.chat.CallEvent
import com.lifeos.app.domain.chat.CallFlow
import com.lifeos.app.domain.chat.CallSignal
import com.lifeos.app.domain.chat.CallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** STUN / TURN servers for one call. */
data class IceServer(val urls: List<String>, val username: String? = null, val credential: String? = null)

/** The microphone, camera and the phone-to-phone connection of one call. */
interface CallMedia {
    /** Makes an offer with every network route in it. */
    suspend fun offer(video: Boolean, ice: List<IceServer>): String
    /** Takes [offer] and returns the answer. */
    suspend fun answer(offer: String, video: Boolean, ice: List<IceServer>): String
    suspend fun useAnswer(sdp: String)
    /** true once connected; false when it failed or dropped for good. */
    val connected: Flow<Boolean>
    fun setMuted(muted: Boolean)
    fun setCamera(on: Boolean)
    fun switchCamera()
    fun setSpeaker(on: Boolean)
    fun close()
}

/** Ringing and the call notifications (Android side). */
interface CallAlerts {
    fun ring(peer: String, video: Boolean)
    fun stopRinging()
    /** The call is connecting or on: keep the app alive with a notice (foreground service). */
    fun inCall(peer: String, video: Boolean)
    fun callOver()
}

/**
 * Runs calls: turns [CallFlow]'s steps into signals, media and notifications. Signals go
 * through the encrypted chat ([send] / [signals]); media goes phone to phone.
 */
class CallManager(
    private val scope: CoroutineScope,
    signals: Flow<Triple<String, CallSignal, Long>>,
    private val send: suspend (String, CallSignal) -> Boolean,
    private val log: suspend (peer: String, callId: String, fromMe: Boolean, text: String) -> Unit,
    private val iceServers: suspend () -> List<IceServer>,
    private val newMedia: () -> CallMedia,
    private val alerts: CallAlerts,
    /** Keeps the chat socket open while a call rings or is on. */
    private val holdLine: (Boolean) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<CallState>(CallState.Idle)
    val state: StateFlow<CallState> = _state
    private val lock = Mutex()
    private var media: CallMedia? = null
    private var ticker: Job? = null
    private var watch: Job? = null
    val muted = MutableStateFlow(false)
    val speaker = MutableStateFlow(false)
    val cameraOn = MutableStateFlow(true)

    init {
        scope.launch { signals.collect { (from, s, at) -> step(CallEvent.Signal(from, s, at)) } }
    }

    /** Starts a call; false when another call is on. */
    suspend fun dial(peer: String, video: Boolean): Boolean {
        if (_state.value.let { it !is CallState.Idle && it !is CallState.Ended }) return false
        step(CallEvent.Dial(peer, UUID.randomUUID().toString().replace("-", ""), video))
        return true
    }

    fun accept() = scope.launch { step(CallEvent.Accept) }
    fun hangup() = scope.launch { step(CallEvent.Hangup) }
    /** The call screen was closed after the call ended. */
    fun dismiss() { if (_state.value is CallState.Ended) _state.value = CallState.Idle }

    fun toggleMute() { muted.value = !muted.value; media?.setMuted(muted.value) }
    fun toggleSpeaker() { speaker.value = !speaker.value; media?.setSpeaker(speaker.value) }
    fun toggleCamera() { cameraOn.value = !cameraOn.value; media?.setCamera(cameraOn.value) }
    fun switchCamera() { media?.switchCamera() }

    suspend fun step(event: CallEvent) {
        val actions = lock.withLock {
            val (next, actions) = CallFlow.next(_state.value, event, now())
            val before = _state.value
            _state.value = next
            if (before !== next) onStateChanged(before, next)
            actions
        }
        for (a in actions) run(a)
    }

    private fun onStateChanged(before: CallState, next: CallState) {
        val live = next !is CallState.Idle && next !is CallState.Ended
        holdLine(live)
        if (live && ticker == null) ticker = scope.launch { while (isActive) { delay(1_000); step(CallEvent.Tick) } }
        if (!live) { ticker?.cancel(); ticker = null }
        if (before is CallState.Incoming && next !is CallState.Incoming) alerts.stopRinging()
        if ((next is CallState.Outgoing || next is CallState.Connecting) && before !is CallState.Connecting) {
            muted.value = false; cameraOn.value = true; speaker.value = next.video()
        }
        if (next is CallState.Outgoing || next is CallState.Connecting) alerts.inCall(next.peer!!, next.video())
    }

    private suspend fun run(a: CallAction) {
        when (a) {
            is CallAction.Send -> send(a.to, a.signal)
            is CallAction.MakeOffer -> {
                val sdp = runCatching { openMedia().offer(a.video, iceServers()) }.getOrNull()
                if (sdp == null || !send(a.to, CallSignal(CallSignal.Kind.Offer, a.callId, a.video, sdp))) step(CallEvent.MediaFailed)
            }
            is CallAction.MakeAnswer -> {
                val sdp = runCatching { openMedia().answer(a.offer, a.video, iceServers()) }.getOrNull()
                if (sdp == null || !send(a.to, CallSignal(CallSignal.Kind.Answer, a.callId, a.video, sdp))) step(CallEvent.MediaFailed)
            }
            is CallAction.UseAnswer -> if (runCatching { media?.useAnswer(a.sdp) }.isFailure) step(CallEvent.MediaFailed)
            CallAction.Ring -> (_state.value as? CallState.Incoming)?.let { alerts.ring(it.peer, it.video) }
            CallAction.StopMedia -> {
                watch?.cancel(); watch = null
                media?.close(); media = null
                alerts.stopRinging()
                alerts.callOver()
            }
            is CallAction.Log -> log(a.peer, a.callId, a.outgoing, CallFlow.logText(a.video, a.outgoing, a.why, a.seconds))
        }
    }

    private fun openMedia(): CallMedia = media ?: newMedia().also { m ->
        media = m
        m.setSpeaker(speaker.value)
        watch = scope.launch { m.connected.collect { ok -> step(if (ok) CallEvent.Connected else CallEvent.MediaFailed) } }
    }

    private fun CallState.video(): Boolean = when (this) {
        is CallState.Outgoing -> video
        is CallState.Incoming -> video
        is CallState.Connecting -> video
        is CallState.Active -> video
        is CallState.Ended -> video
        CallState.Idle -> false
    }
}
