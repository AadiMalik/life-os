package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VaccinesTest {
    private val birth = LocalDate.of(2026, 10, 1)
    private val six = EpiSchedule.visits.first { it.key == "w6" }

    @Test fun dueDatesFollowTheChildsBirthday() {
        assertEquals(birth, EpiSchedule.visits.first().dueDate(birth))
        assertEquals(LocalDate.of(2026, 11, 12), six.dueDate(birth))
        assertEquals(LocalDate.of(2027, 7, 1), EpiSchedule.visits.first { it.key == "m9" }.dueDate(birth))
    }

    @Test fun statusMovesFromUpcomingToDueToOverdue() {
        assertEquals(VaccineStatus.Upcoming, EpiSchedule.status(six, "OPV-1", birth, emptySet(), LocalDate.of(2026, 11, 11)))
        assertEquals(VaccineStatus.Due, EpiSchedule.status(six, "OPV-1", birth, emptySet(), LocalDate.of(2026, 11, 12)))
        assertEquals(VaccineStatus.Due, EpiSchedule.status(six, "OPV-1", birth, emptySet(), LocalDate.of(2026, 12, 10)))
        assertEquals(VaccineStatus.Overdue, EpiSchedule.status(six, "OPV-1", birth, emptySet(), LocalDate.of(2026, 12, 11)))
        assertEquals(VaccineStatus.Given, EpiSchedule.status(six, "OPV-1", birth, setOf("OPV-1"), LocalDate.of(2027, 1, 1)))
    }

    @Test fun nextVisitIsTheFirstWithSomethingLeft() {
        val atBirth = EpiSchedule.visits.first().vaccines.toSet()
        assertEquals("w6", EpiSchedule.nextVisit(birth, atBirth)!!.key)
        assertEquals(listOf("Rota-1"), EpiSchedule.remaining(six, atBirth + setOf("OPV-1", "Penta-1", "PCV-1")))
        assertNull(EpiSchedule.nextVisit(birth, EpiSchedule.visits.flatMap { it.vaccines }.toSet()))
    }

    @Test fun codesAreUnique() {
        val all = EpiSchedule.visits.flatMap { it.vaccines }
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun youngChildCheck() {
        val today = LocalDate.of(2026, 12, 16)
        assertTrue(EpiSchedule.isYoungChild(birth, today))
        assertFalse(EpiSchedule.isYoungChild(LocalDate.of(2015, 1, 1), today))
        assertFalse(EpiSchedule.isYoungChild(null, today))
        assertEquals(Triple(0, 2, 15), EpiSchedule.age(birth, today))
    }
}
