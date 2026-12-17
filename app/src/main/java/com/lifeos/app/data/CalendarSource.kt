package com.lifeos.app.data

import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.FirstLog
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.Reminder
import com.lifeos.app.data.db.ReminderDone
import com.lifeos.app.data.db.SavedDocument
import com.lifeos.app.data.db.ToolEntry
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.domain.CalItem
import com.lifeos.app.domain.CalKind
import com.lifeos.app.domain.CalendarPlan
import com.lifeos.app.domain.EpiSchedule
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.ReminderPlan
import com.lifeos.app.domain.ReminderRule
import com.lifeos.app.domain.Repeat
import com.lifeos.app.domain.ToolKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * Everything with a date: appointments, bills, document expiries, child vaccines, birthdays,
 * medicine doses (taken or not), reminders, tasks, meetings, follow-ups, patients and classes.
 */
class CalendarSource(private val db: LifeOsDatabase, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun month(month: YearMonth, withDoses: Boolean = true): Flow<List<CalItem>> = range(month.atDay(1), month.atEndOfMonth(), withDoses)

    @Suppress("UNCHECKED_CAST")
    fun range(from: LocalDate, to: LocalDate, withDoses: Boolean = true): Flow<List<CalItem>> {
        val fromMillis = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val toMillis = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val flows: List<Flow<List<Any>>> = listOf(
            db.familyDao().observeAll(),
            db.appointmentDao().observeBetween(fromMillis, toMillis),
            db.billDao().observeAllDueBetween(from.toString(), to.toString()),
            db.documentDao().observeAll(),
            db.vaccineDao().observeAll(),
            db.medicineDao().observeAllActive(),
            db.medicineDao().observeLogsBetween(from.toString(), to.toString()),
            db.medicineDao().observeFirstLogs(),
            db.reminderDao().observeAll(),
            db.reminderDao().observeDone(from.toString(), to.toString()),
            db.toolDao().observeForCalendar(from.toString(), to.toString()),
        )
        return combine(flows) { a ->
            build(
                from, to, withDoses,
                a[0] as List<FamilyMember>, a[1] as List<Appointment>, a[2] as List<Bill>, a[3] as List<SavedDocument>, a[4] as List<VaccineDose>,
                a[5] as List<Medicine>, a[6] as List<DoseLog>, a[7] as List<FirstLog>, a[8] as List<Reminder>, a[9] as List<ReminderDone>, a[10] as List<ToolEntry>,
            )
        }
    }

    private fun build(
        from: LocalDate, to: LocalDate, withDoses: Boolean,
        fam: List<FamilyMember>, apps: List<Appointment>, bs: List<Bill>, ds: List<SavedDocument>, vs: List<VaccineDose>,
        meds: List<Medicine>, logs: List<DoseLog>, firstLogs: List<FirstLog>, reminders: List<Reminder>, done: List<ReminderDone>, tools: List<ToolEntry>,
    ): List<CalItem> {
        val names = fam.associate { it.id to it.name }
        val inRange = { d: LocalDate -> !d.isBefore(from) && !d.isAfter(to) }
        val date = { s: String? -> s?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
        val time = { s: String? -> s?.let { runCatching { LocalTime.parse(it) }.getOrNull() } }
        return buildList {
            apps.forEach { a ->
                val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(a.atMillis), zone)
                add(CalItem(at.toLocalDate(), CalKind.Appointment, a.title, names[a.memberId].orEmpty(), at.toLocalTime(), a.memberId, a.done))
            }
            bs.forEach { b ->
                val due = date(b.dueDate) ?: return@forEach
                if (inRange(due)) add(CalItem(due, CalKind.Bill, b.title, ref = b.id, done = b.paidDate != null))
            }
            ds.forEach { d ->
                val exp = date(d.expiryDate) ?: return@forEach
                if (inRange(exp)) add(CalItem(exp, CalKind.Document, d.title, d.holder, ref = d.id))
            }
            val given = vs.groupBy { it.memberId }.mapValues { (_, l) -> l.map { it.code }.toSet() }
            fam.forEach { m ->
                val birth = date(m.birthDate) ?: return@forEach
                var y = from.year
                while (y <= to.year) {
                    val bday = CalendarPlan.birthdayIn(birth, y)
                    if (inRange(bday) && !bday.isBefore(birth)) add(CalItem(bday, CalKind.Birthday, m.name, m.name, ref = m.id))
                    y++
                }
                EpiSchedule.visits.forEach { v ->
                    val due = v.dueDate(birth)
                    val left = EpiSchedule.remaining(v, given[m.id].orEmpty())
                    if (inRange(due) && left.isNotEmpty()) add(CalItem(due, CalKind.Vaccine, left.joinToString(", "), m.name, ref = m.id))
                }
            }
            if (withDoses) {
                // Doses show from the first day a medicine was ticked (or today), so old days are not all "missed".
                val today = LocalDate.now(zone)
                val first = firstLogs.associate { it.medicineId to (date(it.date) ?: today) }
                val taken = logs.map { Triple(it.medicineId, it.date, it.time) }.toSet()
                meds.forEach { med ->
                    val start = minOf(first[med.id] ?: today, today)
                    var d = maxOf(from, start)
                    val times = MedicineSchedule.parseTimes(med.times)
                    while (!d.isAfter(to)) {
                        times.forEach { t ->
                            val title = listOf(med.name, med.dose).filter { it.isNotBlank() }.joinToString(" ")
                            add(CalItem(d, CalKind.Medicine, title, names[med.memberId].orEmpty(), t, med.id, Triple(med.id, d.toString(), t.toString()) in taken))
                        }
                        d = d.plusDays(1)
                    }
                }
            }
            val doneDays = done.map { it.reminderId to it.date }.toSet()
            reminders.forEach { r ->
                val rule = ReminderRule(date(r.startDate) ?: return@forEach, time(r.time), Repeat.fromKey(r.repeat), date(r.untilDate))
                ReminderPlan.days(rule, from, to).forEach { d -> add(CalItem(d, CalKind.Reminder, r.title, r.note, rule.time, r.id, (r.id to d.toString()) in doneDays)) }
            }
            tools.forEach { e ->
                val kind = when (runCatching { ToolKind.valueOf(e.tool) }.getOrNull()) {
                    ToolKind.Tasks -> CalKind.Task
                    ToolKind.Meetings -> CalKind.Meeting
                    ToolKind.FollowUps -> CalKind.FollowUp
                    ToolKind.Patients -> CalKind.Patient
                    ToolKind.Timetable -> CalKind.Class
                    else -> return@forEach
                }
                if (kind == CalKind.Class) {
                    val wd = e.weekday ?: return@forEach
                    var d = from
                    while (!d.isAfter(to)) { if (d.dayOfWeek.value == wd) add(CalItem(d, kind, e.title, e.detail, time(e.time), e.id)); d = d.plusDays(1) }
                } else {
                    val d = date(e.date) ?: return@forEach
                    if (inRange(d)) add(CalItem(d, kind, e.title, e.group.ifBlank { e.detail }, time(e.time), e.id, e.done))
                }
            }
        }
    }
}
