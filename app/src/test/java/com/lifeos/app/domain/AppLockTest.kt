package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test fun goodPinIsAccepted() = assertNull(PinRules.problem("2580", "2580"))

    @Test fun weakOrWrongPinsAreRejected() {
        listOf("123" to "123", "1234567" to "1234567", "12a4" to "12a4", "1111" to "1111", "1234" to "1234", "9876" to "9876", "2580" to "2581")
            .forEach { (pin, confirm) -> assertNotNull("$pin should fail", PinRules.problem(pin, confirm)) }
    }

    @Test fun eachWeakPinGetsItsReason() {
        assertEquals(PinProblem.Length, PinRules.problem("12", "12"))
        assertEquals(PinProblem.Repeated, PinRules.problem("7777", "7777"))
        assertEquals(PinProblem.Run, PinRules.problem("3456", "3456"))
        assertEquals(PinProblem.Mismatch, PinRules.problem("2580", "2581"))
    }

    @Test fun hashMatchesOnlyTheSamePin() {
        val salt = PinHash.newSalt()
        val h = PinHash.hash("2580", salt)
        assertTrue(PinHash.matches("2580", salt, h))
        assertFalse(PinHash.matches("2581", salt, h))
        assertFalse(h.contains("2580"))
    }

    @Test fun saltMakesHashesDifferent() =
        assertNotEquals(PinHash.hash("2580", PinHash.newSalt()), PinHash.hash("2580", PinHash.newSalt()))

    @Test fun locksOnStartAndAfterThirtySecondsAway() {
        assertTrue(LockRules.shouldLock(enabled = true, backgroundedAtMs = null, nowMs = 0))
        assertFalse(LockRules.shouldLock(enabled = true, backgroundedAtMs = 1_000, nowMs = 20_000))
        assertTrue(LockRules.shouldLock(enabled = true, backgroundedAtMs = 1_000, nowMs = 31_000))
        assertFalse(LockRules.shouldLock(enabled = false, backgroundedAtMs = null, nowMs = 0))
    }

    @Test fun waitGrowsAfterFiveWrongPins() {
        assertEquals(0, LockRules.waitRemaining(failures = 4, lastFailureAtMs = 0, nowMs = 0))
        assertEquals(30_000, LockRules.waitRemaining(failures = 5, lastFailureAtMs = 0, nowMs = 0))
        assertEquals(60_000, LockRules.waitRemaining(failures = 6, lastFailureAtMs = 0, nowMs = 0))
        assertEquals(0, LockRules.waitRemaining(failures = 5, lastFailureAtMs = 0, nowMs = 40_000))
    }
}
