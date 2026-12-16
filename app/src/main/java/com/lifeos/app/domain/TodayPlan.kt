package com.lifeos.app.domain

import java.time.Duration
import java.time.LocalTime

/** One thing on today's timeline. Bills, appointments and reminders join as they are built. */
data class PlanItem(
    val time: LocalTime,
    val title: String,
    /** Whose item it is, shown only when the family's items are mixed in; null = nobody named. */
    val who: Who?,
    val kind: Kind,
    val done: Boolean,
    /** Lets the screen act on the item (for a dose: medicine id). */
    val refId: Long = 0,
) {
    enum class Kind { Dose, Bill, Appointment, Reminder }

    /** [name] is null for the user themself ("You"). */
    data class Who(val name: String?)
}

/** A scheduled dose today, as read from the database. */
data class DoseEntry(
    val medicineId: Long,
    val medicine: String,
    val dose: String,
    val memberName: String,
    val memberIsSelf: Boolean,
    val time: LocalTime,
    val taken: Boolean,
)

enum class PlanStatus { Done, Missed, Next, Later }

object TodayPlan {
    /** A dose counts as missed this long after its time. */
    const val MISSED_AFTER_MINUTES = 60L

    fun fromDoses(doses: List<DoseEntry>): List<PlanItem> {
        val showNames = doses.any { !it.memberIsSelf }
        return doses.map { d ->
            PlanItem(
                time = d.time,
                title = listOf(d.medicine, d.dose).filter { it.isNotBlank() }.joinToString(" "),
                who = if (showNames) PlanItem.Who(if (d.memberIsSelf) null else d.memberName) else null,
                kind = PlanItem.Kind.Dose,
                done = d.taken,
                refId = d.medicineId,
            )
        }.sortedWith(compareBy({ it.time }, { it.title }))
    }

    /** The first open item that is not yet missed; null when everything today is done or missed. */
    fun next(items: List<PlanItem>, now: LocalTime): PlanItem? =
        items.firstOrNull { !it.done && !isMissed(it, now) }

    fun isMissed(item: PlanItem, now: LocalTime): Boolean =
        !item.done && now.isAfter(item.time) && Duration.between(item.time, now).toMinutes() >= MISSED_AFTER_MINUTES

    fun status(item: PlanItem, items: List<PlanItem>, now: LocalTime): PlanStatus = when {
        item.done -> PlanStatus.Done
        isMissed(item, now) -> PlanStatus.Missed
        item == next(items, now) -> PlanStatus.Next
        else -> PlanStatus.Later
    }
}
