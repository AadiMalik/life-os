package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Caregiver mode: when a family member's dose is still not marked taken
 * [TodayPlan.MISSED_AFTER_MINUTES] after its time, a chat message goes to the person chosen
 * for them. Facts only (who, which medicine, which time), never advice.
 */
object CaregiverAlert {
    /** When to check whether the dose was taken; never in the past (an alarm that came late checks a minute later). */
    fun checkAt(date: LocalDate, time: LocalTime, now: LocalDateTime): LocalDateTime {
        val at = date.atTime(time).plusMinutes(TodayPlan.MISSED_AFTER_MINUTES)
        return if (at.isAfter(now)) at else now.plusMinutes(1)
    }

    /** One message id per dose, so the same missed dose is never reported twice. */
    fun messageId(medicineId: Long, date: LocalDate, time: LocalTime): String =
        "missed-$medicineId-${date.toString().replace("-", "")}-${time.toString().replace(":", "")}"

    /** Too old to be worth telling (the phone was off all day): skip. */
    fun tooLate(date: LocalDate, time: LocalTime, now: LocalDateTime): Boolean = now.isAfter(date.atTime(time).plusHours(12))
}
