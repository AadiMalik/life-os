package com.lifeos.app.feature.tools

import com.lifeos.app.domain.ToolKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class ToolFormTest {
    @Test fun checksFields() {
        assertEquals(ToolProblem.NoTitle, ToolForm.check(ToolKind.Tasks, " ", "", "", "", null))
        assertEquals(ToolProblem.BadDate, ToolForm.check(ToolKind.FollowUps, "Call", "31/12", "", "", null))
        assertEquals(ToolProblem.BadTime, ToolForm.check(ToolKind.Timetable, "Maths", "", "25:00", "", 1))
        assertEquals(ToolProblem.NoDay, ToolForm.check(ToolKind.Timetable, "Maths", "", "8:00", "", null))
        assertNull(ToolForm.check(ToolKind.Patients, "Sara", "2026-12-20", "9:30", "", null))
        assertNull(ToolForm.check(ToolKind.Pupils, "Ali", "not used", "", "", null))
        assertEquals(LocalTime.of(9, 30), ToolForm.time("9:30"))
    }
}
