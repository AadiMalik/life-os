package com.lifeos.app.data.assistant

import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.AssistantIntent
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.PhoneNotices
import com.lifeos.app.domain.TodayPlan
import com.lifeos.app.domain.VitalType
import com.lifeos.app.data.CalendarSource
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.domain.CalItem
import com.lifeos.app.domain.CalKind
import com.lifeos.app.domain.CalendarPlan
import com.lifeos.app.domain.PrayerName
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** What the assistant found, before it is put into words (in the screen, in the chosen language). */
sealed interface AssistantAnswer {
    /** Missed calls and messages need notification access; [calls] says which was asked. */
    data class NeedsNoticeAccess(val calls: Boolean) : AssistantAnswer
    data object NoticesNotReady : AssistantAnswer
    data object NoMissedCalls : AssistantAnswer
    data class MissedCalls(val calls: List<com.lifeos.app.domain.MissedCall>) : AssistantAnswer
    data object NoNewMessages : AssistantAnswer
    data class NewMessages(val messages: List<com.lifeos.app.domain.NewMessage>) : AssistantAnswer
    data object Unknown : AssistantAnswer
    /** The on-device model is working on it. */
    data object Thinking : AssistantAnswer
    /** The on-device model's answer (from the user's own facts only). */
    data class Ai(val text: String) : AssistantAnswer
    /** A medical decision: not for the assistant. */
    data object AskDoctor : AssistantAnswer
    data object OpenScan : AssistantAnswer
    data object NoBills : AssistantAnswer
    /** Unpaid bills: how many, their total, how many are late, and the one due first. */
    data class Bills(val count: Int, val total: Long, val overdue: Int, val nextTitle: String, val nextDue: LocalDate) : AssistantAnswer
    data object NoMedicines : AssistantAnswer
    /** The next dose today; [missed] are today's doses an hour late and not marked taken. */
    data class NextDose(val medicine: String, val who: String, val time: LocalTime, val missed: Int) : AssistantAnswer
    data class DosesDone(val missed: Int) : AssistantAnswer
    /** "Medicine at 2 PM": the user adds it in Health, where they check the name and dose themselves. */
    data class AddMedicineAt(val time: LocalTime?) : AssistantAnswer
    data object NoReports : AssistantAnswer
    data class Report(val id: Long, val title: String, val who: String, val date: LocalDate) : AssistantAnswer
    data class NoReading(val type: VitalType) : AssistantAnswer
    data class Reading(val type: VitalType, val value: String, val who: String, val memberId: Long, val at: LocalDateTime) : AssistantAnswer
    /** In-app calls come later; for now the chat with that person opens. */
    data class ChatWith(val uid: String, val name: String, val video: Boolean) : AssistantAnswer
    data class NotInChats(val name: String) : AssistantAnswer
    data object Help : AssistantAnswer
    data object NoAppointments : AssistantAnswer
    data class Appointment(val title: String, val who: String, val place: String, val at: LocalDateTime, val memberId: Long) : AssistantAnswer
    /** Dated things from [from] to [from] + [days]; empty when the calendar is free. */
    data class Agenda(val items: List<CalItem>, val from: LocalDate, val days: Int) : AssistantAnswer
    data object NoFamily : AssistantAnswer
    data class NotInFamily(val name: String) : AssistantAnswer
    /** Health facts the user typed in themselves, read back as they are. */
    data class FamilyInfo(val people: List<FamilyMember>) : AssistantAnswer
    /** Medicines with few doses left ([low]); [tracked] says whether any stock is counted at all. */
    data class Stock(val low: List<Pair<String, Int>>, val tracked: Boolean) : AssistantAnswer
    data class Spending(val spent: Long, val earned: Long, val topCategory: String?, val month: YearMonth) : AssistantAnswer
    data class Documents(val items: List<Pair<String, LocalDate>>, val today: LocalDate) : AssistantAnswer
    data object NoBirthdays : AssistantAnswer
    data class Birthday(val name: String, val date: LocalDate, val turns: Int, val today: LocalDate) : AssistantAnswer
    data class Vaccines(val items: List<CalItem>) : AssistantAnswer
    data class Prayer(val name: PrayerName, val at: LocalDateTime) : AssistantAnswer
    data object NoteSaved : AssistantAnswer
    data class Open(val screen: AssistantIntent.Screen) : AssistantAnswer
    data class Now(val at: LocalDateTime) : AssistantAnswer
    /** A reminder was set; [id] opens it to correct or delete. */
    data class ReminderSaved(val id: Long, val title: String, val date: LocalDate, val time: LocalTime?, val repeat: com.lifeos.app.domain.Repeat) : AssistantAnswer
    /** "Remind me" without what to remember. */
    data object ReminderNeedsWhat : AssistantAnswer
    data class ReminderRemoved(val title: String) : AssistantAnswer
    data class NoSuchReminder(val what: String) : AssistantAnswer
    /** More than one reminder fits: the user says which. */
    data class WhichReminder(val titles: List<String>) : AssistantAnswer
    data class TaskSaved(val title: String, val date: LocalDate?) : AssistantAnswer
    data object TaskNeedsWhat : AssistantAnswer
    data class GroceryAdded(val items: List<String>, val list: String) : AssistantAnswer
    data class GroceryRemoved(val items: List<String>) : AssistantAnswer
    data class NotInGrocery(val items: List<String>) : AssistantAnswer
    data object GroceryNeedsWhat : AssistantAnswer
    data object AppointmentHowTo : AssistantAnswer
}

/** Answers commands from the data on this phone. Everything here works offline; nothing leaves the phone. */
private val GROCERY_TITLES = listOf("grocery", "sauda", "shopping", "saman", "samaan", "گروسری", "سودا")

class AssistantBrain(
    private val db: () -> LifeOsDatabase,
    private val notices: NoticeSource? = null,
    private val ownPackage: String = "com.lifeos.app",
    /** The next prayer from the user's prayer settings, if any. */
    private val nextPrayer: (() -> Pair<PrayerName, LocalDateTime>?)? = null,
    /** Saves a text note; returns its id (0 when nothing was saved). */
    private val saveNote: (suspend (String) -> Long)? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun answer(intent: AssistantIntent, now: LocalDateTime = LocalDateTime.now()): AssistantAnswer = when (intent) {
        AssistantIntent.WhoCalled -> fromNotices(calls = true)
        AssistantIntent.ReadMessages -> fromNotices(calls = false)
        AssistantIntent.OpenScan -> AssistantAnswer.OpenScan
        is AssistantIntent.Unknown -> AssistantAnswer.Unknown
        AssistantIntent.BillsDue -> bills(now.toLocalDate())
        is AssistantIntent.MedicineReminder -> if (intent.time != null) AssistantAnswer.AddMedicineAt(intent.time) else doses(now)
        AssistantIntent.LastReport -> report()
        is AssistantIntent.LastVital -> reading(intent.type)
        is AssistantIntent.CallContact -> contact(intent.name, intent.video)
        AssistantIntent.Help -> AssistantAnswer.Help
        AssistantIntent.NextAppointment -> appointment(now)
        AssistantIntent.Agenda -> AssistantAnswer.Agenda(calendar(now.toLocalDate(), AGENDA_DAYS).filter { !it.done }, now.toLocalDate(), AGENDA_DAYS)
        is AssistantIntent.FamilyInfo -> family(intent.name)
        AssistantIntent.MedicineStock -> stock()
        AssistantIntent.Spending -> spending(YearMonth.from(now))
        AssistantIntent.DocumentsExpiring -> documents(now.toLocalDate())
        AssistantIntent.Birthdays -> birthday(now.toLocalDate())
        AssistantIntent.VaccinesDue -> AssistantAnswer.Vaccines(calendar(now.toLocalDate().minusDays(30), 120).filter { it.kind == CalKind.Vaccine })
        AssistantIntent.NextPrayer -> nextPrayer?.invoke()?.let { AssistantAnswer.Prayer(it.first, it.second) } ?: AssistantAnswer.Open(AssistantIntent.Screen.Prayer)
        is AssistantIntent.AddNote -> if ((saveNote?.invoke(intent.text) ?: 0L) > 0L) AssistantAnswer.NoteSaved else AssistantAnswer.Open(AssistantIntent.Screen.Notes)
        is AssistantIntent.Open -> AssistantAnswer.Open(intent.screen)
        AssistantIntent.DateTime -> AssistantAnswer.Now(now)
        is AssistantIntent.AddReminder -> addReminder(intent, now)
        is AssistantIntent.RemoveReminder -> removeReminder(intent.what)
        is AssistantIntent.AddTask -> addTask(intent)
        is AssistantIntent.AddGrocery -> addGrocery(intent.items)
        is AssistantIntent.RemoveGrocery -> removeGrocery(intent.items)
        AssistantIntent.AddAppointment -> AssistantAnswer.AppointmentHowTo
    }

    private suspend fun addReminder(i: AssistantIntent.AddReminder, now: LocalDateTime): AssistantAnswer {
        if (i.what.isBlank()) return AssistantAnswer.ReminderNeedsWhat
        // No day said: today if the time is still ahead, else tomorrow.
        val date = i.date ?: if (i.time != null && !now.toLocalTime().isBefore(i.time)) now.toLocalDate().plusDays(1) else now.toLocalDate()
        val title = i.what.replaceFirstChar(Char::uppercase)
        val id = db().reminderDao().insert(
            com.lifeos.app.data.db.Reminder(
                title = title, startDate = date.toString(), time = i.time?.toString(), repeat = i.repeat.name, createdAtMillis = System.currentTimeMillis(),
            ),
        )
        return AssistantAnswer.ReminderSaved(id, title, date, i.time, i.repeat)
    }

    private suspend fun removeReminder(what: String): AssistantAnswer {
        val all = db().reminderDao().all()
        if (what.isBlank()) return if (all.isEmpty()) AssistantAnswer.NoSuchReminder("") else AssistantAnswer.WhichReminder(all.map { it.title }.take(6))
        val want = what.lowercase()
        val hits = all.filter { it.title.lowercase() == want }.ifEmpty {
            val words = want.split(' ').filter { it.length > 2 }
            all.filter { r -> r.title.lowercase().contains(want) || want.contains(r.title.lowercase()) || words.any { r.title.lowercase().split(' ').contains(it) } }
        }
        return when (hits.size) {
            0 -> AssistantAnswer.NoSuchReminder(what)
            1 -> { db().reminderDao().delete(hits[0].id); AssistantAnswer.ReminderRemoved(hits[0].title) }
            else -> AssistantAnswer.WhichReminder(hits.map { it.title }.take(6))
        }
    }

    private suspend fun addTask(i: AssistantIntent.AddTask): AssistantAnswer {
        if (i.what.isBlank()) return AssistantAnswer.TaskNeedsWhat
        val title = i.what.replaceFirstChar(Char::uppercase)
        db().toolDao().insert(com.lifeos.app.data.db.ToolEntry(tool = com.lifeos.app.domain.ToolKind.Tasks.name, title = title, date = i.date?.toString(), createdAtMillis = System.currentTimeMillis()))
        return AssistantAnswer.TaskSaved(title, i.date)
    }

    /** The grocery list: a to-do list whose title says grocery / sauda / shopping, made when there is none. */
    private suspend fun groceryList(create: Boolean): com.lifeos.app.data.db.Note? {
        val dao = db().noteDao()
        val lists = dao.observeAll().first().filter { it.kind == com.lifeos.app.domain.NoteKind.List.name }
        lists.firstOrNull { n -> GROCERY_TITLES.any { n.title.lowercase().contains(it) } }?.let { return it }
        if (!create) return null
        val at = System.currentTimeMillis()
        val id = dao.insert(com.lifeos.app.data.db.Note(kind = com.lifeos.app.domain.NoteKind.List.name, title = "Grocery list", createdAtMillis = at, updatedAtMillis = at))
        return dao.get(id)
    }

    private suspend fun addGrocery(items: List<String>): AssistantAnswer {
        if (items.isEmpty()) return AssistantAnswer.GroceryNeedsWhat
        val list = groceryList(create = true) ?: return AssistantAnswer.GroceryNeedsWhat
        val dao = db().noteDao()
        val have = dao.items(list.id)
        val open = have.filter { !it.done }.map { it.text.lowercase() }.toSet()
        val add = items.filter { it.lowercase() !in open }
        dao.insertItems(add.mapIndexed { k, t -> com.lifeos.app.data.db.NoteItem(noteId = list.id, text = t.take(500), position = have.size + k) })
        dao.touch(list.id, System.currentTimeMillis())
        return AssistantAnswer.GroceryAdded(items, list.title)
    }

    private suspend fun removeGrocery(items: List<String>): AssistantAnswer {
        if (items.isEmpty()) return AssistantAnswer.GroceryNeedsWhat
        val list = groceryList(create = false) ?: return AssistantAnswer.NotInGrocery(items)
        val dao = db().noteDao()
        val have = dao.items(list.id)
        val removed = mutableListOf<String>()
        items.forEach { want ->
            val hit = have.firstOrNull { it.text.equals(want, true) } ?: have.firstOrNull { it.text.lowercase().contains(want.lowercase()) }
            if (hit != null) { dao.deleteItem(hit.id); removed += hit.text }
        }
        if (removed.isEmpty()) return AssistantAnswer.NotInGrocery(items)
        dao.touch(list.id, System.currentTimeMillis())
        return AssistantAnswer.GroceryRemoved(removed)
    }

    private suspend fun appointment(now: LocalDateTime): AssistantAnswer {
        val from = now.minusHours(1).atZone(zone).toInstant().toEpochMilli()
        val a = db().appointmentDao().observeOpen().first().filter { it.atMillis >= from }.minByOrNull { it.atMillis } ?: return AssistantAnswer.NoAppointments
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(a.atMillis), zone)
        return AssistantAnswer.Appointment(a.title, db().familyDao().get(a.memberId)?.name.orEmpty(), a.place, at, a.memberId)
    }

    /** Calendar items from [from] for [days] days, in date order. */
    private suspend fun calendar(from: LocalDate, days: Int): List<CalItem> {
        val to = from.plusDays(days.toLong() - 1)
        val source = CalendarSource(db(), zone)
        val all = source.range(from, to, withDoses = false).first()
        return all.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }
            .sortedWith(compareBy<CalItem>({ it.date }, { it.time == null }, { it.time }, { it.kind.ordinal }))
    }

    private suspend fun family(name: String?): AssistantAnswer {
        val all = db().familyDao().observeAll().first()
        if (all.isEmpty()) return AssistantAnswer.NoFamily
        if (name == null) return AssistantAnswer.FamilyInfo(all.filter { it.isSelf }.ifEmpty { all })
        val want = name.lowercase()
        val hit = all.filter { it.name.lowercase() == want || it.relation.lowercase() == want }
            .ifEmpty { all.filter { m -> m.name.lowercase().split(' ').any { it == want } || relationWords(m.relation).contains(want) } }
        return if (hit.isEmpty()) AssistantAnswer.NotInFamily(name) else AssistantAnswer.FamilyInfo(hit)
    }

    /** "Mother" is also "ammi", "maa"; "Father" is "abbu", "abu", "papa". */
    private fun relationWords(relation: String): Set<String> = when (relation.lowercase()) {
        "mother", "mom" -> setOf("ammi", "ami", "maa", "amma", "mama", "mother", "mom")
        "father", "dad" -> setOf("abbu", "abu", "abba", "papa", "baba", "father", "dad")
        "wife" -> setOf("wife", "biwi", "begum")
        "husband" -> setOf("husband", "shohar", "miyan")
        "son" -> setOf("son", "beta", "bete")
        "daughter" -> setOf("daughter", "beti")
        else -> setOf(relation.lowercase())
    }

    private suspend fun stock(): AssistantAnswer {
        val meds = db().medicineDao().allActive()
        if (meds.isEmpty()) return AssistantAnswer.NoMedicines
        val counted = meds.filter { it.stock != null }
        val low = counted.filter { MedicineSchedule.needsRefill(it.stock, MedicineSchedule.parseTimes(it.times).size.coerceAtLeast(1)) }
            .sortedBy { it.stock }.map { "${it.name} ${it.dose}".trim() to (it.stock ?: 0) }
        return AssistantAnswer.Stock(low, counted.isNotEmpty())
    }

    private suspend fun spending(month: YearMonth): AssistantAnswer {
        val list = db().moneyDao().observeBetween(month.atDay(1).toString(), month.atEndOfMonth().toString()).first()
        val spent = list.filter { !it.income }
        val top = spent.groupBy { it.category }.maxByOrNull { (_, l) -> l.sumOf { it.amount } }?.key
        return AssistantAnswer.Spending(spent.sumOf { it.amount }, list.filter { it.income }.sumOf { it.amount }, top, month)
    }

    private suspend fun documents(today: LocalDate): AssistantAnswer {
        val soon = today.plusDays(DOC_DAYS)
        val items = db().documentDao().observeAll().first().mapNotNull { d ->
            val exp = d.expiryDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            if (exp.isAfter(soon)) null else d.title to exp
        }.sortedBy { it.second }
        return AssistantAnswer.Documents(items, today)
    }

    private suspend fun birthday(today: LocalDate): AssistantAnswer {
        val next = db().familyDao().observeAll().first().mapNotNull { m ->
            val birth = m.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            var day = CalendarPlan.birthdayIn(birth, today.year)
            if (day.isBefore(today)) day = CalendarPlan.birthdayIn(birth, today.year + 1)
            AssistantAnswer.Birthday(m.name, day, day.year - birth.year, today)
        }.minByOrNull { it.date } ?: return AssistantAnswer.NoBirthdays
        return next
    }

    companion object {
        const val AGENDA_DAYS = 7
        const val DOC_DAYS = 60L
    }

    private fun fromNotices(calls: Boolean): AssistantAnswer {
        val source = notices?.takeIf { it.hasAccess() } ?: return AssistantAnswer.NeedsNoticeAccess(calls)
        val all = source.current() ?: return AssistantAnswer.NoticesNotReady
        return if (calls) PhoneNotices.missedCalls(all).let { if (it.isEmpty()) AssistantAnswer.NoMissedCalls else AssistantAnswer.MissedCalls(it) }
        else PhoneNotices.messages(all, ownPackage).let { if (it.isEmpty()) AssistantAnswer.NoNewMessages else AssistantAnswer.NewMessages(it) }
    }

    private suspend fun bills(today: LocalDate): AssistantAnswer {
        val unpaid = db().billDao().unpaid().map { it to LocalDate.parse(it.dueDate) }.sortedBy { it.second }
        val (first, due) = unpaid.firstOrNull() ?: return AssistantAnswer.NoBills
        return AssistantAnswer.Bills(unpaid.size, unpaid.sumOf { it.first.amount ?: 0 }, unpaid.count { it.second.isBefore(today) }, first.title, due)
    }

    private suspend fun doses(now: LocalDateTime): AssistantAnswer {
        val meds = db().medicineDao().allActive()
        if (meds.isEmpty()) return AssistantAnswer.NoMedicines
        val taken = db().medicineDao().logsForDate(now.toLocalDate().toString()).map { it.medicineId to it.time }.toSet()
        val open = meds.flatMap { m -> MedicineSchedule.parseTimes(m.times).filter { (m.id to it.toString()) !in taken }.map { m to it } }.sortedBy { it.second }
        val clock = now.toLocalTime()
        val late = { t: LocalTime -> !t.isAfter(clock.minusMinutes(TodayPlan.MISSED_AFTER_MINUTES)) && clock.isAfter(t) }
        val missed = open.count { late(it.second) }
        val (med, time) = open.firstOrNull { !late(it.second) } ?: return AssistantAnswer.DosesDone(missed)
        val who = db().familyDao().get(med.memberId)?.name.orEmpty()
        return AssistantAnswer.NextDose("${med.name} ${med.dose}".trim(), who, time, missed)
    }

    private suspend fun report(): AssistantAnswer {
        val r = db().recordDao().latest() ?: return AssistantAnswer.NoReports
        return AssistantAnswer.Report(r.id, r.title, db().familyDao().get(r.memberId)?.name.orEmpty(), LocalDate.parse(r.date))
    }

    private suspend fun reading(type: VitalType): AssistantAnswer {
        val v = db().vitalDao().latest(type.name) ?: return AssistantAnswer.NoReading(type)
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(v.takenAtMillis), ZoneId.systemDefault())
        return AssistantAnswer.Reading(type, com.lifeos.app.domain.Vitals.format(type, v.value, v.value2), db().familyDao().get(v.memberId)?.name.orEmpty(), v.memberId, at)
    }

    private suspend fun contact(name: String, video: Boolean): AssistantAnswer {
        val want = name.trim().lowercase()
        val people = db().chatDao().observeContacts().first().filter { it.name != it.uid }
        val c = people.firstOrNull { it.name.lowercase() == want }
            ?: people.firstOrNull { it.name.lowercase().split(' ').any { w -> w == want } }
            ?: people.firstOrNull { want.length >= 3 && it.name.lowercase().contains(want) }
            ?: return AssistantAnswer.NotInChats(name)
        return AssistantAnswer.ChatWith(c.uid, c.name, video)
    }
}
