package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class AppointmentsTest {
    private val now = LocalDateTime.of(2026, 12, 16, 9, 0)

    @Test fun newAppointmentsNeedTitleAndFutureTime() {
        assertEquals(AppointmentProblem.TitleMissing, Appointments.check(" ", "2026-12-20 17:30", now))
        assertEquals(AppointmentProblem.BadTime, Appointments.check("Dr. Saima", "20 Dec 5pm", now))
        assertEquals(AppointmentProblem.PastTime, Appointments.check("Dr. Saima", "2026-12-15 17:30", now))
        assertNull(Appointments.check("Dr. Saima", "2026-12-15 17:30", now, allowPast = true))
        assertNull(Appointments.check("Dr. Saima", "2026-12-20 17:30", now))
    }

    @Test fun onlyFutureRemindersOfOpenVisitsRing() {
        val slots = listOf(
            AppointmentSlot(1, now.plusDays(1), 60, false),
            AppointmentSlot(2, now.plusMinutes(20), 30, false), // reminder time already passed
            AppointmentSlot(3, now.plusDays(2), null, false), // no reminder wanted
            AppointmentSlot(4, now.plusDays(3), 1440, true), // marked done
            AppointmentSlot(5, now.plusHours(5), 180, false),
        )
        val r = Appointments.reminders(slots, now)
        assertEquals(listOf(5L, 1L), r.map { it.first.id })
        assertEquals(now.plusHours(2), r.first().second)
    }

    @Test fun upcomingAndPast() {
        data class A(val id: Int, val at: LocalDateTime, val done: Boolean = false)
        val list = listOf(A(1, now.plusDays(2)), A(2, now.minusMinutes(30)), A(3, now.minusDays(3)), A(4, now.plusHours(1), done = true))
        assertEquals(listOf(2, 1), Appointments.upcoming(list, { it.at }, { it.done }, now).map { it.id })
        assertEquals(listOf(4, 3), Appointments.past(list, { it.at }, { it.done }, now).map { it.id })
    }

    @Test fun requestCodesDoNotMeetDoseCodes() {
        val highestDose = DoseAlarmPlan.requestCode(999_999, LocalTime.of(23, 59))
        assertTrue(Appointments.requestCode(0) > highestDose)
        assertTrue(Appointments.requestCode(599_999_999) > highestDose)
    }

    @Test fun appointmentsJoinTodayAndAreNeverMissed() {
        val doses = listOf(DoseEntry(1, "Metformin", "500 mg", "Ayesha", true, LocalTime.of(8, 0), true))
        val visits = listOf(AppointmentEntry(7, "Dr. Saima", "Shifa clinic", "Ammi", false, LocalTime.of(10, 0), false))
        val items = TodayPlan.build(doses, visits)
        assertEquals(listOf(PlanItem.Kind.Dose, PlanItem.Kind.Appointment), items.map { it.kind })
        assertEquals("Ammi", items[1].who?.name)
        assertEquals(PlanStatus.Next, TodayPlan.status(items[1], items, LocalTime.of(10, 30)))
        assertEquals(PlanStatus.Past, TodayPlan.status(items[1], items, LocalTime.of(11, 30)))
        assertNull(TodayPlan.next(items, LocalTime.of(11, 30)))
    }
}
