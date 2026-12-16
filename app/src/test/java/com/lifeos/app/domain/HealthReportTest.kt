package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class HealthReportTest {
    private val now = LocalDateTime.of(2026, 12, 16, 9, 0)

    private fun input(vitals: Int = 20) = ReportInput(
        name = "Ammi", relation = "Mother", birthDate = LocalDate.of(1962, 3, 4), bloodGroup = "O+", allergies = null,
        conditions = "Diabetes", emergencyPhone = "+923001234567",
        medicines = listOf(listOf("Metformin", "500 mg", "08:00,20:00", "After food")),
        stoppedMedicines = listOf("Amoxicillin 250 mg"),
        vitals = (0 until vitals).map { i -> Triple(VitalType.Sugar, VitalPoint(now.minusDays(i.toLong()), 120.0 + i), "Fasting") },
        appointments = listOf(ReportAppointment("Dr. Saima", "Shifa clinic", now.plusDays(2), false)),
        vaccines = emptyList(),
        records = listOf(Triple("CBC", "Report", "2026-12-10")),
    )

    @Test fun sectionsInOrderAndEmptyOnesLeftOut() {
        val titles = HealthReport.build(input(), now).map { it.title }
        assertEquals(listOf("Patient", "Current medicines", "Stopped medicines", "Blood sugar", "Appointments", "Saved records (files kept on the phone)"), titles)
    }

    @Test fun patientFactsAreStatedPlainly() {
        val patient = HealthReport.build(input(), now).first().rows.toMap()
        assertEquals("4 Mar 1962 (age 64 y)", patient["Date of birth"])
        assertEquals("None recorded", patient["Allergies"])
        assertEquals("Diabetes", patient["Conditions"])
    }

    @Test fun medicinesShowReadableTimes() {
        val meds = HealthReport.build(input(), now)[1].rows
        assertEquals(listOf("Metformin 500 mg" to "8:00 AM, 8:00 PM · After food"), meds)
    }

    @Test fun vitalsHaveASummaryAndTheMostRecentReadings() {
        val sugar = HealthReport.build(input(), now).first { it.title == "Blood sugar" }.rows
        assertEquals(1 + HealthReport.RECENT_READINGS, sugar.size)
        assertTrue(sugar.first().second.startsWith("20 readings · average 129 · lowest 120 · highest 139 mg/dL"))
        assertEquals("16 Dec 2026, 9:00 AM" to "120 mg/dL (Fasting)", sugar[1])
    }

    @Test fun safeFileName() {
        val f = HealthReport.fileName("Ammi / Mother?", now)
        assertEquals("Medical history - Ammi  Mother - 2026-12-16.pdf", f)
        assertFalse(f.contains('/'))
    }
}
