package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // org.json
class HotwordTest {
    @Test fun hearsTheWakeWord() {
        assertTrue(Hotword.heard("""{"text" : "hey life"}"""))
        assertTrue(Hotword.heard("""{"partial" : "[unk] hi life"}"""))
        assertFalse(Hotword.heard("""{"text" : "[unk]"}"""))
        assertFalse(Hotword.heard("""{"text" : "life"}"""))
        assertFalse(Hotword.heard("not json"))
        assertTrue(Hotword.matches("Hey, Life!"))
        assertEquals("""["hey life","hi life","hello life","[unk]"]""", Hotword.GRAMMAR)
    }

    @Test fun listensOnlyWhenCheap() {
        fun ok(powerSave: Boolean = false, battery: Int = 80, charging: Boolean = false, front: Boolean = true, busy: Boolean = false) =
            Hotword.shouldListen(true, true, true, front, busy, powerSave, battery, charging)
        assertTrue(ok())
        assertFalse(ok(powerSave = true))
        assertFalse(ok(battery = 15))
        assertTrue(ok(battery = 15, charging = true))
        assertFalse(ok(front = false))
        assertFalse(ok(busy = true))
        assertFalse(Hotword.shouldListen(false, true, true, true, false, false, 80, false))
    }

    @Test fun zipEntriesStayInside() {
        assertTrue(Hotword.safeEntry("vosk-model-small-en-us-0.15/am/final.mdl"))
        assertFalse(Hotword.safeEntry("../../shared_prefs/x.xml"))
        assertFalse(Hotword.safeEntry("/etc/passwd"))
        assertFalse(Hotword.safeEntry("a/../../b"))
    }
}
