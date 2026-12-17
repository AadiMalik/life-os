package com.lifeos.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.reminders.DoseReminders
import com.lifeos.app.domain.DoseAlarmPlan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class DoseRemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var reminders: DoseReminders
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private var medId = 0L
    private val spoken = mutableListOf<String>()
    private val today = LocalDate.now()

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        reminders = DoseReminders(app, speaker = { text, locales -> spoken += text(locales.first()); true }) { db }
        DoseReminders.createChannel(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val ammi = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
        medId = db.medicineDao().insert(Medicine(memberId = ammi, name = "Metformin", dose = "500 mg", instructions = "After breakfast", times = "08:00,20:00"))
    }

    @After fun tearDown() = db.close()

    @Test fun caregiverIsToldOnceWhenADoseIsMissed() = runBlocking {
        val sent = mutableListOf<Triple<String, String, String>>()
        reminders.sendMissedDose = { to, text, id -> sent += Triple(to, text, id) }
        val ammi = db.medicineDao().get(medId)!!.memberId
        val t = LocalTime.of(8, 0)
        val day = LocalDate.of(2026, 12, 17)

        // Off by default: the alarm sets no check and nothing is sent.
        reminders.ring(medId, t, today)
        assertTrue(alarms.scheduledAlarms.none { it.operation?.let { op -> shadowOf(op).savedIntent.action } == DoseReminders.ACTION_CHECK })
        reminders.checkMissed(medId, t, day, day.atTime(9, 0))
        assertTrue(sent.isEmpty())

        db.familyDao().setCaregiver(ammi, "u-bilal")
        reminders.ring(medId, t, today)
        assertTrue(alarms.scheduledAlarms.any { it.operation?.let { op -> shadowOf(op).savedIntent.action } == DoseReminders.ACTION_CHECK })
        reminders.checkMissed(medId, t, day, day.atTime(9, 0))
        val (to, text, id) = sent.single()
        assertEquals("u-bilal", to)
        assertTrue(text, text.contains("Ammi") && text.contains("Metformin 500 mg") && text.contains("8:00 AM"))
        assertEquals("missed-$medId-20261217-0800", id)

        // Taken (even late) or far too old: nothing more.
        reminders.takeDose(medId, LocalTime.of(20, 0), day)
        reminders.checkMissed(medId, LocalTime.of(20, 0), day, day.atTime(21, 0))
        reminders.checkMissed(medId, t, day, day.plusDays(1).atTime(9, 0))
        assertEquals(1, sent.size)
    }

    @Test fun oneAlarmPerDoseTime() = runBlocking {
        reminders.rescheduleAll()
        assertEquals(2, alarms.scheduledAlarms.size)
    }

    @Test fun stoppingAMedicineRemovesItsAlarms() = runBlocking {
        reminders.rescheduleAll()
        db.medicineDao().setActive(medId, false)
        reminders.rescheduleAll()
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test fun ringingShowsTheDoseWithTwoButtons() = runBlocking {
        reminders.ring(medId, LocalTime.of(8, 0), today)
        val n = notes.allNotifications.single()
        assertEquals("Ammi · Metformin 500 mg", n.extras.getString("android.title"))
        assertTrue(n.extras.getCharSequence("android.text").toString().contains("8:00 AM"))
        assertEquals(listOf("Taken", "Snooze 10 min"), n.actions.map { it.title.toString() })
    }

    @Test fun takenSavesTheDoseAndClearsTheNotification() = runBlocking {
        val t = LocalTime.of(8, 0)
        reminders.ring(medId, t, today)
        reminders.takeDose(medId, t, today)
        assertEquals(0, notes.allNotifications.size)
        assertEquals(listOf("08:00"), db.medicineDao().logsForDate(today.toString()).map { it.time })
    }

    @Test fun noNotificationForADoseAlreadyTakenOrStopped() = runBlocking {
        val t = LocalTime.of(20, 0)
        reminders.takeDose(medId, t, today)
        reminders.ring(medId, t, today)
        db.medicineDao().setActive(medId, false)
        reminders.ring(medId, LocalTime.of(8, 0), today)
        assertEquals(0, notes.allNotifications.size)
    }

    @Test fun snoozeRingsAgainInTenMinutes() = runBlocking {
        val t = LocalTime.of(8, 0)
        val now = LocalDateTime.now()
        reminders.ring(medId, t, today)
        val before = alarms.scheduledAlarms.size
        reminders.snooze(medId, t, today, now)
        assertEquals(0, notes.allNotifications.size)
        assertEquals(before + 1, alarms.scheduledAlarms.size)
        val expected = now.plusMinutes(DoseAlarmPlan.SNOOZE_MINUTES).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertTrue(alarms.scheduledAlarms.any { it.triggerAtMs == expected })
    }

    @Test fun speaksOnlyWhenTurnedOn() = runBlocking {
        reminders.ring(medId, LocalTime.of(8, 0), today)
        assertEquals(emptyList<String>(), spoken)
        reminders.speakAloud = true
        reminders.ring(medId, LocalTime.of(20, 0), today)
        assertEquals(listOf("Ammi, it's time for Metformin."), spoken)
    }

    @Test fun takingAndUntakingChangesStock() = runBlocking {
        val id = db.medicineDao().insert(Medicine(memberId = 1, name = "Aspirin", dose = "75 mg", instructions = "", times = "08:00", stock = 10))
        val t = LocalTime.of(8, 0)
        reminders.takeDose(id, t, today)
        reminders.takeDose(id, t, today) // a second tap on the same dose uses nothing
        assertEquals(9, db.medicineDao().get(id)!!.stock)
        reminders.untakeDose(id, t, today)
        assertEquals(10, db.medicineDao().get(id)!!.stock)
    }

    @Test fun warnsWhenRunningLowAndWhenOut() = runBlocking {
        val id = db.medicineDao().insert(Medicine(memberId = 1, name = "Aspirin", dose = "75 mg", instructions = "", times = "08:00", stock = 4))
        reminders.takeDose(id, LocalTime.of(8, 0), today)
        assertEquals("Aspirin is running low", notes.allNotifications.single().extras.getString("android.title"))
        assertEquals("Ammi: 3 left, about 3 days. Refill soon.", notes.allNotifications.single().extras.getCharSequence("android.text").toString())
        db.medicineDao().update(db.medicineDao().get(id)!!.copy(stock = 1))
        reminders.takeDose(id, LocalTime.of(8, 0), today.plusDays(1))
        assertEquals("Aspirin has run out", notes.allNotifications.single().extras.getString("android.title"))
    }
}
