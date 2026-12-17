package com.lifeos.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.prayer.PrayerReminders
import com.lifeos.app.data.prayer.PrayerSettings
import com.lifeos.app.domain.PrayerCities
import com.lifeos.app.domain.PrayerName
import com.lifeos.app.domain.PrayerTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class PrayerRemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val karachi = PrayerCities.all.first { it.name == "Karachi" }
    private val day = LocalDate.of(2026, 12, 17)

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        PrayerReminders.createChannel(app)
    }

    @Test fun choicesAreKeptAndRemindersFollowThem() {
        val s = PrayerSettings(app)
        s.update { it.copy(place = karachi) }
        assertEquals(0, alarms.scheduledAlarms.size)
        assertEquals("Karachi", PrayerSettings(app).prefs.value.place.name)

        s.update { it.copy(remind = true) }
        val r = PrayerReminders(app, s)
        val times = PrayerTimes.forDay(day, karachi)
        r.reschedule(day.atTime(13, 0))
        val asr = times.getValue(PrayerName.Asr).atZone(ZoneId.of(karachi.zone)).toInstant().toEpochMilli()
        assertEquals(asr, alarms.scheduledAlarms.single().triggerAtMs)

        // At Asr: a notice, then the alarm moves to Maghrib.
        r.ring(times.getValue(PrayerName.Asr).plusMinutes(1))
        assertTrue(notes.allNotifications.single().extras.getString("android.title")!!.contains("Asr"))
        val maghrib = times.getValue(PrayerName.Maghrib).atZone(ZoneId.of(karachi.zone)).toInstant().toEpochMilli()
        assertEquals(maghrib, alarms.scheduledAlarms.single().triggerAtMs)

        s.update { it.copy(remind = false) }
        assertEquals(0, alarms.scheduledAlarms.size)
    }
}
