package com.lifeos.app.data

import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.CalItem
import com.lifeos.app.domain.CalKind
import com.lifeos.app.domain.CalendarPlan
import com.lifeos.app.domain.EpiSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** Everything with a date, for one month: appointments, bills, document expiries, child vaccines, birthdays. */
class CalendarSource(private val db: LifeOsDatabase, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun month(month: YearMonth): Flow<List<CalItem>> {
        val from = month.atDay(1)
        val to = month.atEndOfMonth()
        val fromMillis = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val toMillis = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val members = db.familyDao().observeAll()
        val appointments = db.appointmentDao().observeBetween(fromMillis, toMillis)
        val bills = db.billDao().observeAllDueBetween(from.toString(), to.toString())
        val docs = db.documentDao().observeAll()
        val vaccines = db.vaccineDao().observeAll()
        return combine(members, appointments, bills, docs, vaccines) { fam, apps, bs, ds, vs ->
            val names = fam.associate { it.id to it.name }
            val inMonth = { d: LocalDate -> !d.isBefore(from) && !d.isAfter(to) }
            buildList {
                apps.forEach { a ->
                    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(a.atMillis), zone)
                    add(CalItem(at.toLocalDate(), CalKind.Appointment, a.title, names[a.memberId].orEmpty(), at.toLocalTime(), a.memberId, a.done))
                }
                bs.forEach { b ->
                    val due = runCatching { LocalDate.parse(b.dueDate) }.getOrNull() ?: return@forEach
                    if (inMonth(due)) add(CalItem(due, CalKind.Bill, b.title, ref = b.id, done = b.paidDate != null))
                }
                ds.forEach { d ->
                    val exp = d.expiryDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@forEach
                    if (inMonth(exp)) add(CalItem(exp, CalKind.Document, d.title, d.holder, ref = d.id))
                }
                val given = vs.groupBy { it.memberId }.mapValues { (_, l) -> l.map { it.code }.toSet() }
                fam.forEach { m ->
                    val birth = m.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@forEach
                    val bday = CalendarPlan.birthdayIn(birth, month.year)
                    if (inMonth(bday) && !bday.isBefore(birth)) add(CalItem(bday, CalKind.Birthday, m.name, m.name, ref = m.id))
                    EpiSchedule.visits.forEach { v ->
                        val due = v.dueDate(birth)
                        val left = EpiSchedule.remaining(v, given[m.id].orEmpty())
                        if (inMonth(due) && left.isNotEmpty()) add(CalItem(due, CalKind.Vaccine, left.joinToString(", "), m.name, ref = m.id))
                    }
                }
            }
        }
    }
}
