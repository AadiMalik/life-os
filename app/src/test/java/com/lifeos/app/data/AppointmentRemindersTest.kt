package com.lifeos.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.reminders.AppointmentReminders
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
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class AppointmentRemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var reminders: AppointmentReminders
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val now = LocalDateTime.now().withSecond(0).withNano(0)
    private var ammi = 0L

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        reminders = AppointmentReminders(app) { db }
        AppointmentReminders.createChannel(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        ammi = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
    }

    @After fun tearDown() = db.close()

    @Test fun alarmRingsAtTheChosenTimeBefore() = runBlocking {
        val visit = now.plusDays(2)
        db.appointmentDao().insert(Appointment(memberId = ammi, title = "Dr. Saima", atMillis = millis(visit), remindBefore = 60))
        db.appointmentDao().insert(Appointment(memberId = ammi, title = "No reminder", atMillis = millis(visit), remindBefore = null))
        reminders.rescheduleAll(now)
        assertEquals(listOf(millis(visit.minusHours(1))), alarms.scheduledAlarms.map { it.triggerAtMs })
    }

    @Test fun doneOrDeletedVisitsLoseTheirAlarm() = runBlocking {
        val id = db.appointmentDao().insert(Appointment(memberId = ammi, title = "Dr. Saima", atMillis = millis(now.plusDays(2))))
        reminders.rescheduleAll(now)
        db.appointmentDao().update(db.appointmentDao().get(id)!!.copy(done = true))
        reminders.rescheduleAll(now)
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test fun ringingShowsWhoWhenAndWhere() = runBlocking {
        val id = db.appointmentDao().insert(Appointment(memberId = ammi, title = "Dr. Saima", place = "Shifa clinic", atMillis = millis(now.plusHours(1))))
        reminders.ring(id, now)
        val n = notes.allNotifications.single()
        assertEquals("Ammi · Dr. Saima", n.extras.getString("android.title"))
        assertTrue(n.extras.getCharSequence("android.text").toString().endsWith("Shifa clinic"))
    }
}
