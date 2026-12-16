package com.lifeos.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.SavedDocument
import com.lifeos.app.data.reminders.DocumentReminders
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
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class DocumentRemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var reminders: DocumentReminders
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val today = LocalDate.now()
    private val now = today.atTime(10, 0)
    private val nine = LocalTime.of(9, 0)

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun doc(expiry: LocalDate?, remind: Int = 30) =
        SavedDocument(kind = "Passport", title = "Passport", number = "AB1234567", holder = "Ayesha", expiryDate = expiry?.toString(), remindDaysBefore = remind, addedAtMillis = 0)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        reminders = DocumentReminders(app) { db }
        DocumentReminders.createChannel(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After fun tearDown() = db.close()

    @Test fun alertsBeforeAWeekBeforeAndOnTheDay() = runBlocking {
        val e = today.plusDays(40)
        db.documentDao().insert(doc(e))
        db.documentDao().insert(doc(null))
        reminders.rescheduleAll(now)
        assertEquals(listOf(e.minusDays(30), e.minusDays(7), e).map { millis(it.atTime(nine)) }, alarms.scheduledAlarms.map { it.triggerAtMs }.sorted())
    }

    @Test fun renewingMovesTheAlerts() = runBlocking {
        val id = db.documentDao().insert(doc(today.plusDays(10), remind = 7))
        reminders.rescheduleAll(now)
        assertEquals(2, alarms.scheduledAlarms.size)
        val renewed = today.plusYears(10)
        db.documentDao().update(db.documentDao().get(id)!!.copy(expiryDate = renewed.toString()))
        reminders.rescheduleAll(now)
        assertEquals(listOf(renewed.minusDays(7), renewed).map { millis(it.atTime(nine)) }, alarms.scheduledAlarms.map { it.triggerAtMs }.sorted())
    }

    @Test fun ringSaysWhenItExpires() = runBlocking {
        val id = db.documentDao().insert(doc(today.plusDays(30)))
        reminders.ring(id, now)
        val n = notes.allNotifications.single()
        assertEquals("Passport · Ayesha", n.extras.getString("android.title"))
        assertTrue(n.extras.getCharSequence("android.text").toString().startsWith("Expires in 30 days"))
    }

    @Test fun deletedDocumentsDoNotRing() = runBlocking {
        val id = db.documentDao().insert(doc(today.plusDays(5)))
        db.documentDao().delete(id)
        reminders.ring(id, now)
        reminders.rescheduleAll(now)
        assertTrue(notes.allNotifications.isEmpty())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
}
