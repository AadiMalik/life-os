package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One dose reminder to put on the phone's alarm clock. */
data class AlarmSlot(val medicineId: Long, val time: LocalTime, val at: LocalDateTime) {
    val date: LocalDate get() = at.toLocalDate()
    val requestCode: Int get() = DoseAlarmPlan.requestCode(medicineId, time)
}

/** Works out when each dose alarm should ring. Pure, so it is tested without a phone. */
object DoseAlarmPlan {
    const val SNOOZE_MINUTES = 10L

    /**
     * Stable id for a medicine's daily time, used for the alarm and its notification.
     * Fits in an Int for the first million medicines (1440 minutes a day each).
     */
    fun requestCode(medicineId: Long, time: LocalTime): Int =
        ((medicineId % 1_000_000) * 1440 + time.hour * 60 + time.minute).toInt()

    /** Refill notifications use the lowest ids, below every snooze id. */
    fun refillCode(medicineId: Long): Int = Int.MIN_VALUE + (medicineId % 500_000_000).toInt()

    /** Snoozed alarms use negative ids so they never replace the daily alarm. */
    fun snoozeCode(requestCode: Int): Int = -requestCode - 1

    /**
     * The next alarm for every time of every active medicine, strictly after [now].
     * A dose already marked taken today (taken early) rings again tomorrow instead.
     * [medicines] are (id, "08:00,20:00") pairs; [takenToday] holds (id, "HH:mm") pairs.
     */
    fun upcoming(medicines: List<Pair<Long, String>>, now: LocalDateTime, takenToday: Set<Pair<Long, String>>): List<AlarmSlot> {
        val today = now.toLocalDate()
        return medicines.flatMap { (id, times) ->
            MedicineSchedule.parseTimes(times).map { t ->
                val todayAt = today.atTime(t)
                val ringToday = todayAt.isAfter(now) && (id to t.toString()) !in takenToday
                AlarmSlot(id, t, if (ringToday) todayAt else todayAt.plusDays(1))
            }
        }.sortedBy { it.at }
    }
}
