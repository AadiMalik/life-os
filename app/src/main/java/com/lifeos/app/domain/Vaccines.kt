package com.lifeos.app.domain

import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

/** One visit on the schedule, e.g. "6 weeks", with the vaccines given at it. */
data class VaccineVisit(val key: String, val weeks: Int = 0, val months: Int = 0, val vaccines: List<String>) {
    fun dueDate(birth: LocalDate): LocalDate = birth.plusWeeks(weeks.toLong()).plusMonths(months.toLong())
}

enum class VaccineStatus { Given, Overdue, Due, Upcoming }

/**
 * Pakistan's Expanded Programme on Immunization (EPI) routine schedule for children, as
 * published by the Federal EPI and WHO EMRO (BCG, OPV, Hep B, Pentavalent, PCV, Rota, IPV, MR
 * and TCV). It is a guide only: the child's own EPI card and health worker decide. The app shows
 * that on the screen. Codes are stored, so the list can change without losing records.
 */
object EpiSchedule {
    val visits = listOf(
        VaccineVisit("birth", vaccines = listOf("BCG", "OPV-0", "Hep B")),
        VaccineVisit("w6", weeks = 6, vaccines = listOf("OPV-1", "Penta-1", "PCV-1", "Rota-1")),
        VaccineVisit("w10", weeks = 10, vaccines = listOf("OPV-2", "Penta-2", "PCV-2", "Rota-2")),
        VaccineVisit("w14", weeks = 14, vaccines = listOf("OPV-3", "Penta-3", "PCV-3", "IPV-1")),
        VaccineVisit("m9", months = 9, vaccines = listOf("MR-1", "IPV-2", "TCV")),
        VaccineVisit("m15", months = 15, vaccines = listOf("MR-2")),
    )

    /** A dose this many days late is "overdue"; until then it is simply "due". */
    const val OVERDUE_AFTER_DAYS = 28L

    /** The card is shown for children under this age (or whenever doses are recorded). */
    const val SHOW_UNTIL_YEARS = 5

    fun status(visit: VaccineVisit, code: String, birth: LocalDate, given: Set<String>, today: LocalDate): VaccineStatus {
        if (code in given) return VaccineStatus.Given
        val due = visit.dueDate(birth)
        return when {
            today.isBefore(due) -> VaccineStatus.Upcoming
            ChronoUnit.DAYS.between(due, today) > OVERDUE_AFTER_DAYS -> VaccineStatus.Overdue
            else -> VaccineStatus.Due
        }
    }

    /** The first visit with a dose still to give; null when everything is recorded. */
    fun nextVisit(birth: LocalDate, given: Set<String>): VaccineVisit? =
        visits.firstOrNull { v -> v.vaccines.any { it !in given } }

    fun remaining(visit: VaccineVisit, given: Set<String>): List<String> = visit.vaccines.filter { it !in given }

    fun isYoungChild(birth: LocalDate?, today: LocalDate): Boolean =
        birth != null && !birth.isAfter(today) && Period.between(birth, today).years < SHOW_UNTIL_YEARS

    /** "3 months", "1 year 2 months": an age line for the card. Returns (years, months, days). */
    fun age(birth: LocalDate, today: LocalDate): Triple<Int, Int, Int> {
        val p = Period.between(birth, today)
        return Triple(p.years, p.months, p.days)
    }
}
