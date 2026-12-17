package com.lifeos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class CrashCatcherTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun keepsTheLastThree() {
        val c = CrashCatcher(tmp.newFolder())
        assertNull(c.latest())
        val t = LocalDateTime.of(2026, 12, 17, 10, 0)
        repeat(5) { c.save(IllegalArgumentException("secret $it"), t.plusMinutes(it.toLong())) }
        assertEquals(3, c.reports().size)
        assertTrue(c.latest()!!.contains("2026-12-17 10:04"))
        c.clear()
        assertNull(c.latest())
    }
}
