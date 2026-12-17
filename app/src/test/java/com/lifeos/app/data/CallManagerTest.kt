package com.lifeos.app.data

import com.lifeos.app.data.call.CallAlerts
import com.lifeos.app.data.call.CallManager
import com.lifeos.app.data.call.CallMedia
import com.lifeos.app.data.call.IceServer
import com.lifeos.app.domain.chat.CallEnd
import com.lifeos.app.domain.chat.CallFlow
import com.lifeos.app.domain.chat.CallSignal
import com.lifeos.app.domain.chat.CallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two phones' call managers wired to each other, with pretend media. */
@RunWith(RobolectricTestRunner::class) // org.json in CallSignal
class CallManagerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var clock = 1_000_000L

    private class FakeMedia(val name: String) : CallMedia {
        val link = Channel<Boolean>(Channel.CONFLATED)
        var closed = false
        var answered: String? = null
        override val connected: Flow<Boolean> = link.receiveAsFlow()
        override suspend fun offer(video: Boolean, ice: List<IceServer>) = "offer-from-$name"
        override suspend fun answer(offer: String, video: Boolean, ice: List<IceServer>): String { link.trySend(true); return "answer-to-$offer" }
        override suspend fun useAnswer(sdp: String) { answered = sdp; link.trySend(true) }
        override fun setMuted(muted: Boolean) {}
        override fun setCamera(on: Boolean) {}
        override fun switchCamera() {}
        override fun setSpeaker(on: Boolean) {}
        override fun close() { closed = true }
    }

    private class Alerts : CallAlerts {
        val events = mutableListOf<String>()
        override fun ring(peer: String, video: Boolean) { events += "ring $peer" }
        override fun stopRinging() { events += "stop" }
        override fun inCall(peer: String, video: Boolean) { events += "in-call" }
        override fun callOver() { events += "over" }
    }

    private inner class Phone(val uid: String) {
        val inbox = MutableSharedFlow<Triple<String, CallSignal, Long>>(extraBufferCapacity = 16)
        var other: Phone? = null
        var online = true
        val logs = mutableListOf<String>()
        val media = mutableListOf<FakeMedia>()
        val alerts = Alerts()
        val calls = CallManager(
            scope, inbox,
            send = { to, s -> if (online) { other!!.inbox.emit(Triple(uid, s, clock)); true } else false },
            log = { peer, _, fromMe, text -> logs += "$peer $fromMe $text" },
            iceServers = { emptyList() },
            newMedia = { FakeMedia(uid).also { media += it } },
            alerts = alerts,
            now = { clock },
        )
    }

    @After fun tearDown() { scope.cancel() }

    private suspend fun waitFor(p: Phone, check: (CallState) -> Boolean) = withTimeout(5_000) { p.calls.state.first(check) }

    @Test fun voiceCallFromRingToHangup() = runBlocking {
        val a = Phone("ayesha"); val b = Phone("bilal")
        a.other = b; b.other = a
        delay(100) // let both start listening
        assertTrue(a.calls.dial("bilal", video = false))
        waitFor(b) { it is CallState.Incoming }
        withTimeout(5_000) { while (b.alerts.events.isEmpty()) delay(10) }
        assertEquals("ring ayesha", b.alerts.events.first())
        b.calls.accept()
        waitFor(a) { it is CallState.Active }
        waitFor(b) { it is CallState.Active }
        assertEquals("answer-to-offer-from-ayesha", a.media.single().answered)
        clock += 65_000
        a.calls.hangup()
        waitFor(b) { it is CallState.Ended }
        waitFor(a) { it is CallState.Ended }
        withTimeout(5_000) { while (a.logs.isEmpty() || b.logs.isEmpty() || !b.alerts.events.contains("over")) delay(10) }
        assertTrue(a.media.single().closed && b.media.single().closed)
        assertEquals(listOf("bilal true " + CallFlow.logText(false, true, CallEnd.Done, 65)), a.logs)
        assertEquals(listOf("ayesha false " + CallFlow.logText(false, false, CallEnd.Done, 65)), b.logs)
        assertTrue(b.alerts.events.contains("over"))
    }

    @Test fun declinedAndOfflineCalls() = runBlocking {
        val a = Phone("ayesha"); val b = Phone("bilal")
        a.other = b; b.other = a
        delay(100)
        a.calls.dial("bilal", video = true)
        waitFor(b) { it is CallState.Incoming }
        b.calls.hangup()
        val ended = waitFor(a) { it is CallState.Ended } as CallState.Ended
        assertEquals(CallEnd.Declined, ended.why)
        a.calls.dismiss()

        a.online = false
        a.calls.dial("bilal", video = false)
        assertEquals(CallEnd.Failed, (waitFor(a) { it is CallState.Ended } as CallState.Ended).why)
    }
}
