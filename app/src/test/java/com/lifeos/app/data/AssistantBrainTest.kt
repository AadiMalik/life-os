package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.assistant.AssistantAnswer
import com.lifeos.app.data.assistant.AssistantBrain
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.DoseLog
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.Vital
import com.lifeos.app.domain.AssistantIntentParser
import com.lifeos.app.domain.VitalType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class AssistantBrainTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var brain: AssistantBrain
    private val now = LocalDateTime.of(2026, 12, 17, 14, 0)
    private var ammi = 0L

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        brain = AssistantBrain({ db })
        ammi = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
    }

    @After fun tearDown() = db.close()

    private suspend fun ask(text: String) = brain.answer(AssistantIntentParser.parse(text), now)

    @Test fun emptyPhoneGivesHelpfulAnswers() = runBlocking {
        assertEquals(AssistantAnswer.NoBills, ask("bills this month"))
        assertEquals(AssistantAnswer.NoMedicines, ask("meri dawai"))
        assertEquals(AssistantAnswer.NoReports, ask("last report"))
        assertEquals(AssistantAnswer.NoReading(VitalType.Sugar), ask("sugar kitni thi"))
        assertEquals(AssistantAnswer.NotInChats("Bilal"), ask("call bilal"))
        assertEquals(AssistantAnswer.OpenScan, ask("scan karo"))
    }

    @Test fun billsAreCountedAndTheFirstDueNamed() = runBlocking {
        db.billDao().insert(Bill(kind = "Electricity", title = "LESCO", amount = 7_450, dueDate = "2026-12-15", addedAtMillis = 0))
        db.billDao().insert(Bill(kind = "Gas", title = "SNGPL", amount = 2_100, dueDate = "2026-12-22", addedAtMillis = 0))
        db.billDao().insert(Bill(kind = "Water", title = "WASA", dueDate = "2026-12-10", paidDate = "2026-12-09", addedAtMillis = 0))
        assertEquals(AssistantAnswer.Bills(2, 9_550, 1, "LESCO", LocalDate.of(2026, 12, 15)), ask("bills"))
    }

    @Test fun nextDoseAndMissedOnes() = runBlocking {
        val met = db.medicineDao().insert(Medicine(memberId = ammi, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00,20:00"))
        db.medicineDao().insert(Medicine(memberId = ammi, name = "Panadol", dose = "", instructions = "", times = "12:00"))
        assertEquals(AssistantAnswer.NextDose("Metformin 500 mg", "Ammi", LocalTime.of(20, 0), 2), ask("medicine"))
        db.medicineDao().logDose(DoseLog(medicineId = met, date = "2026-12-17", time = "08:00", takenAtMillis = 0))
        assertEquals(AssistantAnswer.NextDose("Metformin 500 mg", "Ammi", LocalTime.of(20, 0), 1), ask("dawai"))
        // A time means "add one": the user does it in Health and checks the dose themselves.
        assertEquals(AssistantAnswer.AddMedicineAt(LocalTime.of(14, 0)), ask("Medicine at 2 PM"))
    }

    @Test fun lastReportAndReading() = runBlocking {
        db.recordDao().insert(MedicalRecord(memberId = ammi, title = "CBC", kind = "Report", date = "2026-12-10", fileName = "a", mimeType = "image/jpeg", addedAtMillis = 1))
        val id = db.recordDao().insert(MedicalRecord(memberId = ammi, title = "HbA1c", kind = "Report", date = "2026-12-12", fileName = "b", mimeType = "image/jpeg", addedAtMillis = 2))
        assertEquals(AssistantAnswer.Report(id, "HbA1c", "Ammi", LocalDate.of(2026, 12, 12)), ask("meri last report"))

        val at = LocalDateTime.of(2026, 12, 16, 9, 30)
        db.vitalDao().insert(Vital(memberId = ammi, type = "BloodPressure", value = 128.0, value2 = 82.0, takenAtMillis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
        assertEquals(AssistantAnswer.Reading(VitalType.BloodPressure, "128/82", "Ammi", ammi, at), ask("Ammi ka last BP"))
    }

    @Test fun missedCallsAndMessagesNeedAccessFirst() = runBlocking {
        assertEquals(AssistantAnswer.NeedsNoticeAccess(calls = true), ask("who called me?"))
        var access = false
        var shown: List<com.lifeos.app.domain.PhoneNotice>? = null
        val source = object : com.lifeos.app.data.assistant.NoticeSource {
            override fun hasAccess() = access
            override fun current() = shown
        }
        val b = AssistantBrain({ db }, source, "com.lifeos.app")
        val call = AssistantIntentParser.parse("kis ki call aayi")
        val msgs = AssistantIntentParser.parse("mere messages parh do")
        assertEquals(AssistantAnswer.NeedsNoticeAccess(calls = false), b.answer(msgs, now))
        access = true
        assertEquals(AssistantAnswer.NoticesNotReady, b.answer(call, now))
        shown = emptyList()
        assertEquals(AssistantAnswer.NoMissedCalls, b.answer(call, now))
        assertEquals(AssistantAnswer.NoNewMessages, b.answer(msgs, now))
        shown = listOf(
            com.lifeos.app.domain.PhoneNotice("com.google.android.dialer", "Phone", "missed_call", "Missed call", "Ammi", atMillis = 5),
            com.lifeos.app.domain.PhoneNotice("com.whatsapp", "WhatsApp", "msg", "Bilal", "Kahan ho?", atMillis = 6),
        )
        assertEquals(listOf("Ammi"), (b.answer(call, now) as AssistantAnswer.MissedCalls).calls.map { it.who })
        assertEquals(listOf("Bilal: Kahan ho?"), (b.answer(msgs, now) as AssistantAnswer.NewMessages).messages.map { "${it.from}: ${it.text}" })
    }

    @Test fun callFindsTheChatByName() = runBlocking {
        db.chatDao().saveContact(ChatContact("u-bilal", "Bilal Ahmed", null, 0))
        db.chatDao().saveContact(ChatContact("u-x", "u-x", null, 0))
        assertEquals(AssistantAnswer.ChatWith("u-bilal", "Bilal Ahmed", true), ask("video call bilal"))
        assertEquals(AssistantAnswer.ChatWith("u-bilal", "Bilal Ahmed", false), ask("bilal ahmed ko call karo"))
    }

    @Test fun appointmentsAgendaAndBirthdays() = runBlocking {
        assertEquals(AssistantAnswer.NoAppointments, ask("next appointment"))
        assertEquals(AssistantAnswer.Agenda(emptyList(), now.toLocalDate(), 7), ask("aaj kya hai"))
        val at = LocalDateTime.of(2026, 12, 19, 17, 0)
        db.appointmentDao().insert(com.lifeos.app.data.db.Appointment(memberId = ammi, title = "Dr. Saima", place = "Clinic", atMillis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
        assertEquals(AssistantAnswer.Appointment("Dr. Saima", "Ammi", "Clinic", at, ammi), ask("meri appointment kab hai"))
        val week = ask("this week") as AssistantAnswer.Agenda
        assertEquals(listOf("Dr. Saima"), week.items.map { it.title })

        assertEquals(AssistantAnswer.NoBirthdays, ask("birthday"))
        db.familyDao().insert(FamilyMember(name = "Sara", relation = "Daughter", birthDate = "2020-01-05"))
        assertEquals(AssistantAnswer.Birthday("Sara", LocalDate.of(2027, 1, 5), 7, now.toLocalDate()), ask("agli salgirah"))
    }

    @Test fun familyFactsStockMoneyDocs() = runBlocking {
        db.familyDao().update(db.familyDao().get(ammi)!!.copy(bloodGroup = "B+", allergies = "Penicillin"))
        val info = ask("ammi ka blood group") as AssistantAnswer.FamilyInfo
        assertEquals(listOf("B+"), info.people.map { it.bloodGroup })
        assertEquals(AssistantAnswer.NotInFamily("Bilal"), ask("bilal ka blood group"))

        db.medicineDao().insert(Medicine(memberId = ammi, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00,20:00", stock = 4))
        db.medicineDao().insert(Medicine(memberId = ammi, name = "Panadol", dose = "", instructions = "", times = "12:00", stock = 30))
        assertEquals(AssistantAnswer.Stock(listOf("Metformin 500 mg" to 4), true), ask("dawai ka stock"))

        db.moneyDao().insert(com.lifeos.app.data.db.MoneyEntry(income = false, amount = 3_000, category = "Food", date = "2026-12-02", addedAtMillis = 0))
        db.moneyDao().insert(com.lifeos.app.data.db.MoneyEntry(income = false, amount = 1_000, category = "Fuel", date = "2026-12-05", addedAtMillis = 0))
        db.moneyDao().insert(com.lifeos.app.data.db.MoneyEntry(income = true, amount = 50_000, category = "Salary", date = "2026-12-01", addedAtMillis = 0))
        db.moneyDao().insert(com.lifeos.app.data.db.MoneyEntry(income = false, amount = 9_000, category = "Rent", date = "2026-11-30", addedAtMillis = 0))
        assertEquals(AssistantAnswer.Spending(4_000, 50_000, "Food", java.time.YearMonth.of(2026, 12)), ask("is mahine ka kharcha"))

        db.documentDao().insert(com.lifeos.app.data.db.SavedDocument(kind = "Passport", title = "Passport", expiryDate = "2027-01-20", addedAtMillis = 0))
        db.documentDao().insert(com.lifeos.app.data.db.SavedDocument(kind = "Cnic", title = "CNIC", expiryDate = "2030-01-01", addedAtMillis = 0))
        assertEquals(AssistantAnswer.Documents(listOf("Passport" to LocalDate.of(2027, 1, 20)), now.toLocalDate()), ask("documents expiring"))
    }

    @Test fun notesPrayerAndScreens() = runBlocking {
        val saved = mutableListOf<String>()
        val b = AssistantBrain(
            { db },
            nextPrayer = { com.lifeos.app.domain.PrayerName.Asr to now.withHour(15) },
            saveNote = { saved += it; 1L },
        )
        assertEquals(AssistantAnswer.NoteSaved, b.answer(AssistantIntentParser.parse("note likho doodh lana"), now))
        assertEquals(listOf("doodh lana"), saved)
        assertEquals(AssistantAnswer.Prayer(com.lifeos.app.domain.PrayerName.Asr, now.withHour(15)), b.answer(AssistantIntentParser.parse("next namaz"), now))
        assertEquals(AssistantAnswer.Open(com.lifeos.app.domain.AssistantIntent.Screen.Settings), b.answer(AssistantIntentParser.parse("settings kholo"), now))
        assertEquals(AssistantAnswer.Now(now), b.answer(AssistantIntentParser.parse("time kya hai"), now))
        assertEquals(AssistantAnswer.Help, b.answer(AssistantIntentParser.parse("help"), now))
    }

    private suspend fun say(text: String) = brain.answer(AssistantIntentParser.parse(text, now.toLocalDate()), now)

    @Test fun setsAndRemovesReminders() = runBlocking {
        val a = say("kal 5 baje doctor ke paas jana yaad dilana") as AssistantAnswer.ReminderSaved
        assertEquals("Doctor ke paas jana", a.title)
        assertEquals(now.toLocalDate().plusDays(1), a.date)
        assertEquals(LocalTime.of(17, 0), a.time)
        // A time already past today goes to tomorrow; one still ahead stays today.
        assertEquals(now.toLocalDate().plusDays(1), (say("remind me at 9 am to call Ammi") as AssistantAnswer.ReminderSaved).date)
        val evening = say("remind me at 8 pm to lock the door") as AssistantAnswer.ReminderSaved
        assertEquals(now.toLocalDate(), evening.date)
        assertEquals("Lock the door", evening.title)
        assertEquals(com.lifeos.app.domain.Repeat.Daily, (say("har roz 9 baje plants ko pani dena yaad dilana") as AssistantAnswer.ReminderSaved).repeat)
        assertEquals(AssistantAnswer.ReminderNeedsWhat, say("reminder lagao"))
        assertEquals(4, db.reminderDao().all().size)

        assertEquals(AssistantAnswer.ReminderRemoved("Lock the door"), say("lock the door wala reminder hatao"))
        assertEquals(AssistantAnswer.NoSuchReminder("gym"), say("delete reminder gym"))
        assertEquals(3, db.reminderDao().all().size)
    }

    @Test fun addsTasksAndGroceryItems() = runBlocking {
        val t = say("task add karo report bhejna kal") as AssistantAnswer.TaskSaved
        assertEquals("Report bhejna", t.title)
        assertEquals(now.toLocalDate().plusDays(1), t.date)
        assertEquals(1, db.toolDao().observe("Tasks").first().size)

        val g = say("doodh, anday aur cheeni grocery mein dalo") as AssistantAnswer.GroceryAdded
        assertEquals(listOf("Doodh", "Anday", "Cheeni"), g.items)
        say("add rice to shopping list")
        val list = db.noteDao().observeAll().first().single()
        assertEquals("Grocery list", list.title)
        assertEquals(listOf("Doodh", "Anday", "Cheeni", "Rice"), db.noteDao().items(list.id).map { it.text })
        // Adding again does not make a second line.
        say("doodh grocery mein dalo")
        assertEquals(4, db.noteDao().items(list.id).size)

        assertEquals(AssistantAnswer.GroceryRemoved(listOf("Anday")), say("grocery se anday hatao"))
        assertEquals(AssistantAnswer.NotInGrocery(listOf("Mango")), say("remove mango from grocery list"))
        assertEquals(AssistantAnswer.AppointmentHowTo, say("appointment add karo"))
    }
}
