package com.lifeos.app.domain.chat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class MediaCryptoTest {
    @Test fun sealAndOpen() {
        val plain = "voice note".toByteArray()
        val s = MediaCrypto.seal(plain)
        assertEquals(plain.size + 28, s.bytes.size)
        assertArrayEquals(plain, MediaCrypto.open(s.bytes, s.key))
        // Every file gets its own key.
        val t = MediaCrypto.seal(plain)
        assertThrows(E2eException::class.java) { MediaCrypto.open(s.bytes, t.key) }
        val changed = s.bytes.copyOf().also { it[20] = (it[20] + 1).toByte() }
        assertThrows(E2eException::class.java) { MediaCrypto.open(changed, s.key) }
    }

    @Test fun mediaPayloadRoundTrip() {
        val ref = MediaRef(MediaType.Voice, "123e4567-e89b-12d3-a456-426614174000", ByteArray(32) { 3 }, "audio/mp4", "", 2048, 24_000)
        val p = ChatPayload.decode(ChatPayload.media("m1", "", 9, ref).encode())!!
        assertEquals(ChatPayload.MEDIA, p.type)
        assertEquals(ref, p.media)
        // An id that is not the server's format is refused (no path tricks).
        val bad = ChatPayload.media("m2", "", 9, ref.copy(id = "../../etc")).encode()
        assertNull(ChatPayload.decode(bad))
        assertNull(ChatPayload.decode(ChatPayload.text("t", "hi", 1).encode())!!.media)
    }
}
