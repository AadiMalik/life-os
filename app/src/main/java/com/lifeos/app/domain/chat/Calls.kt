package com.lifeos.app.domain.chat

import org.json.JSONObject

/**
 * Call setup messages. They travel end-to-end encrypted inside chat messages ([ChatPayload.CALL]),
 * so the server only sees "a message", never who calls whom. ICE candidates are gathered first
 * and sent inside the offer / answer SDP (no trickle), so a call needs just two messages.
 */
data class CallSignal(val kind: Kind, val callId: String, val video: Boolean = false, val sdp: String = "") {
    enum class Kind { Offer, Answer, End, Decline, Busy }

    fun encode(): String = JSONObject().put("k", kind.name).put("c", callId).put("v", video).put("sdp", sdp).toString()

    companion object {
        const val MAX_SDP = 30_000
        private val id = Regex("[0-9a-f]{32}")

        fun decode(s: String): CallSignal? = runCatching {
            val o = JSONObject(s)
            val kind = Kind.valueOf(o.getString("k"))
            val c = o.getString("c")
            val sdp = o.optString("sdp")
            if (!id.matches(c) || sdp.length > MAX_SDP) return null
            if ((kind == Kind.Offer || kind == Kind.Answer) && sdp.isBlank()) return null
            CallSignal(kind, c, o.optBoolean("v"), sdp)
        }.getOrNull()
    }
}

/** Why a call ended, as the call log shows it. */
enum class CallEnd { Done, Missed, Declined, Busy, Failed, Unanswered, Cancelled }

/** One call as this phone sees it. */
sealed interface CallState {
    val peer: String?
    data object Idle : CallState { override val peer: String? = null }
    /** This phone is calling; [sdp] is the offer sent. */
    data class Outgoing(override val peer: String, val callId: String, val video: Boolean, val startedAt: Long) : CallState
    /** Someone is calling this phone; [offer] waits for Accept. */
    data class Incoming(override val peer: String, val callId: String, val video: Boolean, val offer: String, val startedAt: Long) : CallState
    /** Answer sent / received; media is connecting. */
    data class Connecting(override val peer: String, val callId: String, val video: Boolean, val outgoing: Boolean) : CallState
    data class Active(override val peer: String, val callId: String, val video: Boolean, val outgoing: Boolean, val since: Long) : CallState
    data class Ended(override val peer: String, val callId: String, val video: Boolean, val outgoing: Boolean, val why: CallEnd, val seconds: Long) : CallState
}

/** What happened, fed to [CallFlow.next]. */
sealed interface CallEvent {
    data class Dial(val peer: String, val callId: String, val video: Boolean) : CallEvent
    data class Signal(val from: String, val signal: CallSignal, val sentAt: Long) : CallEvent
    data object Accept : CallEvent
    data object Hangup : CallEvent
    data object Connected : CallEvent
    data object MediaFailed : CallEvent
    /** Checked every second while ringing. */
    data object Tick : CallEvent
}

/** What the phone must do after a step. */
sealed interface CallAction {
    data class Send(val to: String, val signal: CallSignal) : CallAction
    /** Make an offer (outgoing) and send it. */
    data class MakeOffer(val to: String, val callId: String, val video: Boolean) : CallAction
    /** Take the offer and send an answer. */
    data class MakeAnswer(val to: String, val callId: String, val video: Boolean, val offer: String) : CallAction
    data class UseAnswer(val sdp: String) : CallAction
    data object Ring : CallAction
    data object StopMedia : CallAction
    /** Record in the chat with [peer]. */
    data class Log(val peer: String, val callId: String, val video: Boolean, val outgoing: Boolean, val why: CallEnd, val seconds: Long) : CallAction
}

object CallFlow {
    /** How long a phone rings before the caller gives up. */
    const val RING_MS = 45_000L
    /** An offer older than this (the phone was offline) is a missed call, not a ringing one. */
    const val STALE_MS = 40_000L
    /** Connecting longer than this fails. */
    const val CONNECT_MS = 30_000L

    fun next(state: CallState, event: CallEvent, now: Long): Pair<CallState, List<CallAction>> {
        fun end(peer: String, callId: String, video: Boolean, outgoing: Boolean, why: CallEnd, seconds: Long = 0, vararg first: CallAction) =
            CallState.Ended(peer, callId, video, outgoing, why, seconds) to (first.toList() + CallAction.StopMedia + CallAction.Log(peer, callId, video, outgoing, why, seconds))

        return when (event) {
            is CallEvent.Dial -> if (state.busy()) state to emptyList()
            else CallState.Outgoing(event.peer, event.callId, event.video, now) to listOf(CallAction.MakeOffer(event.peer, event.callId, event.video))

            is CallEvent.Signal -> {
                val s = event.signal
                val fromPeer = event.from == state.peer && s.callId == state.callId()
                when {
                    s.kind == CallSignal.Kind.Offer && now - event.sentAt > STALE_MS ->
                        state to listOf(CallAction.Log(event.from, s.callId, s.video, false, CallEnd.Missed, 0))
                    s.kind == CallSignal.Kind.Offer && state.busy() ->
                        if (s.callId == state.callId()) state to emptyList()
                        else state to listOf(CallAction.Send(event.from, CallSignal(CallSignal.Kind.Busy, s.callId)), CallAction.Log(event.from, s.callId, s.video, false, CallEnd.Missed, 0))
                    s.kind == CallSignal.Kind.Offer -> CallState.Incoming(event.from, s.callId, s.video, s.sdp, now) to listOf(CallAction.Ring)
                    !fromPeer -> state to emptyList()
                    s.kind == CallSignal.Kind.Answer && state is CallState.Outgoing ->
                        CallState.Connecting(state.peer, state.callId, state.video, true) to listOf(CallAction.UseAnswer(s.sdp))
                    s.kind == CallSignal.Kind.Decline && state is CallState.Outgoing -> end(state.peer, state.callId, state.video, true, CallEnd.Declined)
                    s.kind == CallSignal.Kind.Busy && state is CallState.Outgoing -> end(state.peer, state.callId, state.video, true, CallEnd.Busy)
                    s.kind == CallSignal.Kind.End -> when (state) {
                        is CallState.Incoming -> end(state.peer, state.callId, state.video, false, CallEnd.Missed)
                        is CallState.Active -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Done, (now - state.since) / 1000)
                        is CallState.Connecting -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Failed)
                        is CallState.Outgoing -> end(state.peer, state.callId, state.video, true, CallEnd.Unanswered)
                        else -> state to emptyList()
                    }
                    else -> state to emptyList()
                }
            }

            CallEvent.Accept -> if (state is CallState.Incoming)
                CallState.Connecting(state.peer, state.callId, state.video, false) to listOf(CallAction.MakeAnswer(state.peer, state.callId, state.video, state.offer))
            else state to emptyList()

            CallEvent.Connected -> if (state is CallState.Connecting)
                CallState.Active(state.peer, state.callId, state.video, state.outgoing, now) to emptyList()
            else state to emptyList()

            CallEvent.Hangup -> when (state) {
                is CallState.Outgoing -> end(state.peer, state.callId, state.video, true, CallEnd.Cancelled, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                is CallState.Incoming -> end(state.peer, state.callId, state.video, false, CallEnd.Declined, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.Decline, state.callId)))
                is CallState.Connecting -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Cancelled, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                is CallState.Active -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Done, (now - state.since) / 1000, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                else -> state to emptyList()
            }

            CallEvent.MediaFailed -> when (state) {
                is CallState.Outgoing -> end(state.peer, state.callId, state.video, true, CallEnd.Failed, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                is CallState.Connecting -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Failed, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                is CallState.Active -> end(state.peer, state.callId, state.video, state.outgoing, CallEnd.Done, (now - state.since) / 1000, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                else -> state to emptyList()
            }

            CallEvent.Tick -> when {
                state is CallState.Outgoing && now - state.startedAt > RING_MS ->
                    end(state.peer, state.callId, state.video, true, CallEnd.Unanswered, 0, CallAction.Send(state.peer, CallSignal(CallSignal.Kind.End, state.callId)))
                state is CallState.Incoming && now - state.startedAt > RING_MS + 5_000 -> end(state.peer, state.callId, state.video, false, CallEnd.Missed)
                else -> state to emptyList()
            }
        }
    }

    private fun CallState.busy() = this !is CallState.Idle && this !is CallState.Ended

    fun CallState.callId(): String? = when (this) {
        is CallState.Outgoing -> callId
        is CallState.Incoming -> callId
        is CallState.Connecting -> callId
        is CallState.Active -> callId
        is CallState.Ended -> callId
        CallState.Idle -> null
    }

    /** The call log line stored in the chat: "call:video:out:Done:125". */
    fun logText(video: Boolean, outgoing: Boolean, why: CallEnd, seconds: Long) =
        "call:" + (if (video) "video" else "voice") + ":" + (if (outgoing) "out" else "in") + ":" + why.name + ":" + seconds

    data class LogLine(val video: Boolean, val outgoing: Boolean, val why: CallEnd, val seconds: Long)

    fun parseLog(text: String): LogLine? {
        val p = text.split(':')
        if (p.size != 5 || p[0] != "call") return null
        val why = runCatching { CallEnd.valueOf(p[3]) }.getOrNull() ?: return null
        return LogLine(p[1] == "video", p[2] == "out", why, p[4].toLongOrNull() ?: 0)
    }

    fun duration(seconds: Long): String = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}
