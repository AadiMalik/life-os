package com.lifeos.app.domain.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class MediaPartsTest {
    @Test fun splitsAndJoinsBack() {
        val bytes = Random(1).nextBytes(2_000_001)
        val parts = MediaParts.split(bytes)
        assertEquals(listOf(900_000, 900_000, 200_001), parts.map { it.size })
        assertArrayEquals(bytes, MediaParts.join(parts, bytes.size))
    }

    @Test fun exactMultipleAndSmallFiles() {
        assertEquals(2, MediaParts.split(ByteArray(1_800_000)).size)
        assertEquals(1, MediaParts.split(ByteArray(10)).size)
        // The biggest chat file fits in a few dozen parts, each under Firestore's 1 MiB.
        assertEquals(28, MediaParts.split(ByteArray(24 * 1024 * 1024 + 28)).size)
    }

    @Test fun missingPartIsNoFile() {
        val parts = MediaParts.split(Random(2).nextBytes(1_000_000))
        assertNull(MediaParts.join(parts.take(1), 1_000_000))
    }

    @Test fun idsAreRandomHex() {
        val a = MediaParts.newId()
        assertEquals(32, a.length)
        assertEquals(true, a.all { it in "0123456789abcdef" })
        assertNotEquals(a, MediaParts.newId())
    }
}
