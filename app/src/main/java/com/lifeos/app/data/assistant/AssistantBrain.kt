package com.lifeos.app.data.assistant

import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.AssistantIntent
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.PhoneNotices
import com.lifeos.app.domain.TodayPlan
import com.lifeos.app.domain.VitalType
import kotlinx.coroutines.flow.first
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
}

/** Answers commands from the data on this phone. Everything here works offline; nothing leaves the phone. */
class AssistantBrain(private val db: () -> LifeOsDatabase, private val notices: NoticeSource? = null, private val ownPackage: String = "com.lifeos.app") {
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
