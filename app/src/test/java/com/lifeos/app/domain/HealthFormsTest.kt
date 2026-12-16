package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class HealthFormsTest {
    @Test fun medicineNeedsNameAndTimes() {
        assertEquals(FormProblem.NameMissing, MedicineForm.check(" ", "08:00"))
        assertEquals(FormProblem.NoTimes, MedicineForm.check("Metformin", " , "))
        assertEquals(FormProblem.BadTime, MedicineForm.check("Metformin", "08:00, 25:00"))
        assertEquals(FormProblem.BadTime, MedicineForm.check("Metformin", "8 am"))
        assertNull(MedicineForm.check("Metformin", "8, 20.30"))
    }

    @Test fun timesAreParsedLeniently() {
        assertEquals(LocalTime.of(8, 0), MedicineForm.parseTime("8"))
        assertEquals(LocalTime.of(20, 30), MedicineForm.parseTime("20.30"))
        assertNull(MedicineForm.parseTime("12:60"))
    }

    @Test fun timesAreSortedWithoutRepeats() {
        assertEquals("08:00,13:00,20:00", MedicineForm.normalizeTimes("20:00, 8, 13:00, 08:00"))
    }

    @Test fun bloodGroupsAreNormalized() {
        assertEquals("B+", MemberForm.normalizeBloodGroup("b+ve"))
        assertEquals("O-", MemberForm.normalizeBloodGroup("O negative"))
        assertEquals("AB+", MemberForm.normalizeBloodGroup("ab +"))
        assertEquals("", MemberForm.normalizeBloodGroup("  "))
        assertNull(MemberForm.normalizeBloodGroup("C+"))
    }

    @Test fun phonesKeepPlusAndDigits() {
        assertEquals("+923001234567", MemberForm.normalizePhone("+92 300 123-4567"))
        assertEquals("03001234567", MemberForm.normalizePhone("0300 1234567"))
        assertEquals("", MemberForm.normalizePhone(""))
        assertNull(MemberForm.normalizePhone("12345"))
        assertNull(MemberForm.normalizePhone("call me"))
    }

    @Test fun memberCheckOrder() {
        assertEquals(FormProblem.NameMissing, MemberForm.check("", "x", "x"))
        assertEquals(FormProblem.BadBloodGroup, MemberForm.check("Ammi", "Z", ""))
        assertEquals(FormProblem.BadPhone, MemberForm.check("Ammi", "B+", "12"))
        assertNull(MemberForm.check("Ammi", "", ""))
    }

    @Test fun birthDatesMustBeRealAndPast() {
        val today = java.time.LocalDate.of(2026, 12, 16)
        assertEquals("2026-10-01", MemberForm.normalizeBirthDate(" 2026-10-01 ", today))
        assertEquals("", MemberForm.normalizeBirthDate("", today))
        assertNull(MemberForm.normalizeBirthDate("2027-01-01", today))
        assertNull(MemberForm.normalizeBirthDate("1/10/2026", today))
        assertEquals(FormProblem.BadBirthDate, MemberForm.check("Ali", "", "", "soon"))
    }
}
