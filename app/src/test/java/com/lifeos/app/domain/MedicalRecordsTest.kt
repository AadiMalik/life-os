package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MedicalRecordsTest {
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun onlyImagesAndPdfsAreAccepted() {
        assertTrue(MedicalRecords.isSupported("image/jpeg"))
        assertTrue(MedicalRecords.isSupported("application/pdf"))
        assertFalse(MedicalRecords.isSupported("video/mp4"))
        assertFalse(MedicalRecords.isSupported(null))
        assertEquals("jpg", MedicalRecords.extensionFor("image/jpeg"))
        assertEquals("pdf", MedicalRecords.extensionFor("application/pdf"))
    }

    @Test fun titleIsSuggestedFromTheFileName() {
        assertEquals("lab report 2026 12", MedicalRecords.suggestTitle("lab_report-2026-12.pdf"))
        assertEquals("", MedicalRecords.suggestTitle(null))
    }

    @Test fun datesMustBeRealAndNotInTheFuture() {
        assertEquals(LocalDate.of(2026, 3, 1), MedicalRecords.parseDate(" 2026-03-01 ", today).first)
        assertEquals(RecordProblem.BadDate, MedicalRecords.parseDate("1/3/2026", today).second)
        assertEquals(RecordProblem.FutureDate, MedicalRecords.parseDate("2026-12-17", today).second)
        assertEquals(RecordProblem.TitleMissing, MedicalRecords.check(" ", "2026-12-16", today))
        assertNull(MedicalRecords.check("CBC", "2026-12-16", today))
    }

    @Test fun recordsAreGroupedByMonthNewestFirst() {
        val dates = listOf("2026-11-02", "2026-12-10", "2025-12-31", "2026-12-01").map(LocalDate::parse)
        val groups = MedicalRecords.groupByMonth(dates) { it }
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11), YearMonth.of(2025, 12)), groups.map { it.first })
        assertEquals(listOf(LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-01")), groups.first().second)
    }

    @Test fun unknownKindIsOther() {
        assertEquals(RecordKind.XRay, RecordKind.fromName("XRay"))
        assertEquals(RecordKind.Other, RecordKind.fromName("Scan"))
    }
}
