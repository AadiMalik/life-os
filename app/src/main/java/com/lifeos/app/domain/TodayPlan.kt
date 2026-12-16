package com.lifeos.app.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** One thing on today's timeline: a dose, an appointment or a bill. */
data class PlanItem(
    val time: LocalTime,
    val title: String,
    /** Whose item it is, shown only when the family's items are mixed in; null = nobody named. */
    val who: Who?,
    val kind: Kind,
    val done: Boolean,
    /** Lets the screen act on the item (for a dose: medicine id; for an appointment: its id). */
    val refId: Long = 0,
    /** Extra line, e.g. an appointment's place. */
    val place: String = "",
    /** For a bill: how many days past its due date (0 = due today). */
    val overdueDays: Long = 0,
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

/** A visit today, as read from the database. */
data class AppointmentEntry(
    val id: Long,
    val title: String,
    val place: String,
    val memberName: String,
    val memberIsSelf: Boolean,
    val time: LocalTime,
    val done: Boolean,
)

/** A bill due today or earlier and not paid, or one paid today; read from the database. */
data class BillEntry(val id: Long, val title: String, val amount: Long?, val due: LocalDate, val paid: Boolean)

/** [Past]: an appointment more than an hour after its start (not "missed": it may well have happened). */
enum class PlanStatus { Done, Missed, Next, Later, Past }

object TodayPlan {
    /** A dose counts as missed this long after its time. */
    const val MISSED_AFTER_MINUTES = 60L

    fun fromDoses(doses: List<DoseEntry>): List<PlanItem> = build(doses, emptyList())

    /**
     * Doses, appointments and bills together. Names show when anyone other than the user is in the plan.
     * Bills sit at their alert time (9:00), with the amount in the title; overdue ones say by how much.
     */
    fun build(doses: List<DoseEntry>, appointments: List<AppointmentEntry>, bills: List<BillEntry> = emptyList(), today: LocalDate = LocalDate.now()): List<PlanItem> {
        val showNames = doses.any { !it.memberIsSelf } || appointments.any { !it.memberIsSelf }
        val visits = appointments.map { a ->
            PlanItem(
                time = a.time, title = a.title,
                who = if (showNames) PlanItem.Who(if (a.memberIsSelf) null else a.memberName) else null,
                kind = PlanItem.Kind.Appointment, done = a.done, refId = a.id, place = a.place,
            )
        }
        val dosesItems = doses.map { d ->
            PlanItem(
                time = d.time,
                title = listOf(d.medicine, d.dose).filter { it.isNotBlank() }.joinToString(" "),
                who = if (showNames) PlanItem.Who(if (d.memberIsSelf) null else d.memberName) else null,
                kind = PlanItem.Kind.Dose,
                done = d.taken,
                refId = d.medicineId,
            )
        }
        val billItems = bills.map { b ->
            PlanItem(
                time = Bills.ALERT_TIME, title = listOfNotNull(b.title, b.amount?.let(Rupees::full)).joinToString(" · "), who = null,
                kind = PlanItem.Kind.Bill, done = b.paid, refId = b.id, overdueDays = ChronoUnit.DAYS.between(b.due, today).coerceAtLeast(0),
            )
        }
        return (visits + dosesItems + billItems).sortedWith(compareBy({ it.time }, { it.title }))
    }

    /** The first open item that is not yet missed or over; null when nothing is left today. */
    fun next(items: List<PlanItem>, now: LocalTime): PlanItem? =
        items.firstOrNull { !it.done && !isMissed(it, now) && !isOver(it, now) }

    /** Only doses can be missed. */
    fun isMissed(item: PlanItem, now: LocalTime): Boolean =
        item.kind == PlanItem.Kind.Dose && !item.done && lateBy(item, now) >= MISSED_AFTER_MINUTES

    /** Only appointments are over: a bill stays open until it is paid. */
    fun isOver(item: PlanItem, now: LocalTime): Boolean =
        item.kind == PlanItem.Kind.Appointment && !item.done && lateBy(item, now) >= MISSED_AFTER_MINUTES

    private fun lateBy(item: PlanItem, now: LocalTime): Long =
        if (now.isAfter(item.time)) Duration.between(item.time, now).toMinutes() else 0

    fun status(item: PlanItem, items: List<PlanItem>, now: LocalTime): PlanStatus = when {
        item.done -> PlanStatus.Done
        isMissed(item, now) -> PlanStatus.Missed
        isOver(item, now) -> PlanStatus.Past
        item == next(items, now) -> PlanStatus.Next
        else -> PlanStatus.Later
    }
}
