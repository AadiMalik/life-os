package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ProfessionToolsTest {
    private val thu = LocalDate.of(2026, 12, 17)

    @Test fun todaysClassesInOrder() {
        val l = listOf(
            ToolLine(1, "Physics", weekday = 4, time = LocalTime.of(11, 0)),
            ToolLine(2, "Maths", weekday = 4, time = LocalTime.of(8, 30)),
            ToolLine(3, "Urdu", weekday = 5, time = LocalTime.of(8, 30)),
        )
        assertEquals(listOf("Maths", "Physics"), ProfessionTools.classesOn(l, thu).map { it.title })
    }

    @Test fun followUpsDueAndOverdue() {
        val l = listOf(
            ToolLine(1, "Call Rashid", date = thu.minusDays(2)),
            ToolLine(2, "Send quote", date = thu),
            ToolLine(3, "Next week", date = thu.plusDays(7)),
            ToolLine(4, "Done one", date = thu.minusDays(1), done = true),
            ToolLine(5, "No date"),
        )
        assertEquals(listOf("Call Rashid", "Send quote"), ProfessionTools.dueBy(l, thu).map { it.title })
        assertEquals(1, ProfessionTools.overdue(l, thu))
    }

    @Test fun patientsAndAttendance() {
        val p = listOf(ToolLine(1, "Bilal", date = thu, time = LocalTime.of(18, 0)), ToolLine(2, "Sara", date = thu, time = LocalTime.of(10, 0)), ToolLine(3, "Zain", date = thu.plusDays(1)))
        assertEquals(listOf("Sara", "Bilal"), ProfessionTools.patientsOn(p, thu).map { it.title })

        val pupils = listOf(ToolLine(1, "Ali", group = "7-B"), ToolLine(2, "Hina", group = "7-B"), ToolLine(3, "Ahmed", group = "6-A"), ToolLine(4, "Zoya", group = "7-B"))
        val byClass = ProfessionTools.classes(pupils)
        assertEquals(listOf("6-A", "7-B"), byClass.keys.toList())
        assertEquals(listOf("Ali", "Hina", "Zoya"), byClass.getValue("7-B").map { it.title })
        assertEquals(Triple(1, 2, 3), ProfessionTools.attendance(byClass.getValue("7-B"), mapOf(1L to true, 2L to false, 3L to true)))
    }
}
