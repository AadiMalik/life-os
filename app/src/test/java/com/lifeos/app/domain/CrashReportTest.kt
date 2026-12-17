package com.lifeos.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportTest {
    @Test fun leavesOutMessages() {
        val e = IllegalStateException("Ammi metformin 500mg ali@example.com", RuntimeException("/data/user/0/com.lifeos.app/files/records/cnic.jpg"))
        val r = CrashReport.of(e, "0.9.12", 34, "Samsung A15", "2026-12-17 10:00")
        assertTrue(r.startsWith("Life OS 0.9.12 · Android API 34 · Samsung A15"))
        assertTrue(r.contains("java.lang.IllegalStateException"))
        assertTrue(r.contains("Caused by: java.lang.RuntimeException"))
        assertTrue(r.contains("CrashReportTest.leavesOutMessages:"))
        listOf("Ammi", "metformin", "example.com", "cnic", "/data/").forEach { assertFalse(it, r.contains(it)) }
    }

    @Test fun issueLinkIsEncoded() {
        val u = CrashReport.issueUrl("o/r", "Life OS 1\njava.lang.NullPointerException\n  at a.B.c:1")
        assertTrue(u.startsWith("https://github.com/o/r/issues/new?title=Crash%3A%20NullPointerException&body="))
        assertFalse(u.contains(" "))
    }
}
