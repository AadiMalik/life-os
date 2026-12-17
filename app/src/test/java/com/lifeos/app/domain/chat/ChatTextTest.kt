package com.lifeos.app.domain.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class ChatTextTest {
    private val zone = ZoneOffset.ofHours(5)
    private fun ms(y: Int, mo: Int, d: Int, h: Int = 12, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).toInstant(zone).toEpochMilli()

    @Test fun emailHashMatchesServer() {
        assertEquals(ChatText.emailHash("ali@example.com"), ChatText.emailHash(" Ali@Example.com "))
        assertEquals("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08", ChatText.emailHash("test"))
    }

    @Test fun hashesSkipJunkAndDuplicates() {
        val h = ChatText.hashes(listOf("a@b.co", "A@B.co ", "nope", "x@y"))
        assertEquals(listOf("a@b.co"), h.values.toList())
    }

    @Test fun emails() {
        assertTrue(ChatText.isEmail(" sara@mail.pk "))
        assertFalse(ChatText.isEmail("sara@mail"))
        assertFalse(ChatText.isEmail("sara mail@x.pk"))
    }

    @Test fun labels() {
        val now = ms(2026, 12, 16, 15)
        assertEquals(ChatWhen.Time("09:05"), ChatText.label(ms(2026, 12, 16, 9, 5), now, zone))
        assertEquals(ChatWhen.Yesterday, ChatText.label(ms(2026, 12, 15, 23, 59), now, zone))
        assertEquals(ChatWhen.Weekday("Fri"), ChatText.label(ms(2026, 12, 11), now, zone))
        assertEquals(ChatWhen.Date("2 Dec"), ChatText.label(ms(2026, 12, 2), now, zone))
        assertEquals(ChatWhen.Date("30 Dec 2025"), ChatText.label(ms(2025, 12, 30), now, zone))
        // A clock a little ahead on the other phone still reads as today.
        assertEquals(ChatWhen.Time("15:10"), ChatText.label(ms(2026, 12, 16, 15, 10), now, zone))
    }

    @Test fun mediaLabels() {
        assertEquals("0:24", ChatText.duration(23_600))
        assertEquals("12:05", ChatText.duration(725_000))
        assertEquals("1:02:03", ChatText.duration(3_723_000))
        assertEquals("900 B", ChatText.size(900))
        assertEquals("820 KB", ChatText.size(820 * 1024))
        assertEquals("3.4 MB", ChatText.size((3.4 * 1024 * 1024).toLong()))
        assertEquals(MediaType.Photo, ChatText.typeFor("image/jpeg"))
        assertEquals(MediaType.File, ChatText.typeFor("image/svg+xml"))
        assertEquals(MediaType.Video, ChatText.typeFor("video/mp4"))
        assertEquals(MediaType.File, ChatText.typeFor("application/pdf"))
        assertEquals("report.pdf", ChatText.safeName("../../report.pdf", "file"))
        assertEquals("a_b.txt", ChatText.safeName("a:b.txt", "file"))
        assertEquals("file", ChatText.safeName("..", "file"))
        assertEquals("file", ChatText.safeName(null, "file"))
    }

    @Test fun initialsAndSearch() {
        assertEquals("K", ChatText.initial("  kamran"))
        assertEquals("?", ChatText.initial(""))
        assertTrue(ChatText.matches(" amm", "Ammi", "hello"))
        assertTrue(ChatText.matches("", "x"))
        assertFalse(ChatText.matches("zz", "Ammi", "hello"))
    }
}
