package com.lifeos.app.domain.chat

import com.lifeos.app.domain.chat.CallSignal.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // org.json
class CallsTest {
    private val id = "0123456789abcdef0123456789abcdef"

    @Test fun signalsRoundTripAndBadOnesAreDropped() {
        val s = CallSignal(Kind.Offer, id, true, "v=0\r\n")
        assertEquals(s, CallSignal.decode(s.encode()))
        assertNull(CallSignal.decode(CallSignal(Kind.Offer, id, true, "").encode()))
        assertNull(CallSignal.decode(CallSignal(Kind.End, "short").encode()))
        assertNull(CallSignal.decode("{\"k\":\"Nope\",\"c\":\"$id\"}"))
    }

    @Test fun anAnsweredCall() {
        var (s, a) = CallFlow.next(CallState.Idle, CallEvent.Dial("bilal", id, false), 0)
        assertEquals(listOf(CallAction.MakeOffer("bilal", id, false)), a)
        CallFlow.next(s, CallEvent.Signal("bilal", CallSignal(Kind.Answer, id, sdp = "ans"), 1_000), 2_000).let { s = it.first; a = it.second }
        assertEquals(listOf(CallAction.UseAnswer("ans")), a)
        s = CallFlow.next(s, CallEvent.Connected, 3_000).first
        assertTrue(s is CallState.Active)
        CallFlow.next(s, CallEvent.Hangup, 128_000).let { s = it.first; a = it.second }
        assertEquals(CallState.Ended("bilal", id, false, true, CallEnd.Done, 125), s)
        assertEquals(
            listOf(CallAction.Send("bilal", CallSignal(Kind.End, id)), CallAction.StopMedia, CallAction.Log("bilal", id, false, true, CallEnd.Done, 125)), a,
        )
    }

    @Test fun incomingDeclinedMissedBusyAndStale() {
        val offer = CallEvent.Signal("ammi", CallSignal(Kind.Offer, id, true, "sdp"), 10_000)
        val (ringing, ring) = CallFlow.next(CallState.Idle, offer, 11_000)
        assertEquals(listOf(CallAction.Ring), ring)
        // Decline
        val (declined, d) = CallFlow.next(ringing, CallEvent.Hangup, 12_000)
        assertEquals(CallEnd.Declined, (declined as CallState.Ended).why)
        assertEquals(CallAction.Send("ammi", CallSignal(Kind.Decline, id)), d.first())
        // Caller gave up first
        val (missed, _) = CallFlow.next(ringing, CallEvent.Signal("ammi", CallSignal(Kind.End, id), 20_000), 20_000)
        assertEquals(CallEnd.Missed, (missed as CallState.Ended).why)
        // Someone else calls while ringing → busy for them, missed in their chat
        val other = "fedcba9876543210fedcba9876543210"
        val (still, b) = CallFlow.next(ringing, CallEvent.Signal("bilal", CallSignal(Kind.Offer, other, false, "x"), 12_000), 12_000)
        assertEquals(ringing, still)
        assertEquals(CallAction.Send("bilal", CallSignal(Kind.Busy, other)), b.first())
        // An offer fetched a minute late does not ring
        val (idle, late) = CallFlow.next(CallState.Idle, offer, 10_000 + 60_000)
        assertEquals(CallState.Idle, idle)
        assertEquals(listOf(CallAction.Log("ammi", id, true, false, CallEnd.Missed, 0)), late)
        // Signals from someone else for another call are ignored
        assertEquals(ringing, CallFlow.next(ringing, CallEvent.Signal("bilal", CallSignal(Kind.End, other), 0), 12_000).first)
    }

    @Test fun ringingTimesOut() {
        val (s, _) = CallFlow.next(CallState.Idle, CallEvent.Dial("bilal", id, true), 0)
        assertEquals(s, CallFlow.next(s, CallEvent.Tick, 30_000).first)
        val (e, a) = CallFlow.next(s, CallEvent.Tick, 46_000)
        assertEquals(CallEnd.Unanswered, (e as CallState.Ended).why)
        assertEquals(CallAction.Send("bilal", CallSignal(Kind.End, id)), a.first())
    }

    @Test fun callLogLines() {
        val t = CallFlow.logText(true, false, CallEnd.Missed, 0)
        assertEquals(CallFlow.LogLine(true, false, CallEnd.Missed, 0), CallFlow.parseLog(t))
        assertNull(CallFlow.parseLog("group_created"))
        assertEquals("2:05", CallFlow.duration(125))
        assertEquals("1:00:01", CallFlow.duration(3601))
    }
}
