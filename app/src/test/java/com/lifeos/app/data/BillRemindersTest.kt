package com.lifeos.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.reminders.BillReminders
import kotlinx.coroutines.flow.first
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
class BillRemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var reminders: BillReminders
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val today = LocalDate.now()
    private val now = today.atTime(10, 0)

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun bill(due: LocalDate, repeat: Boolean = false) =
        Bill(kind = "Electricity", title = "LESCO", reference = "07 11234", amount = 7450, amountAfterDue = 8195, dueDate = due.toString(), month = "2026-12", repeatMonthly = repeat, addedAtMillis = 0)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        reminders = BillReminders(app) { db }
        BillReminders.createChannel(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After fun tearDown() = db.close()

    @Test fun alertsBeforeAndOnTheDueDateUntilPaid() = runBlocking {
        val id = db.billDao().insert(bill(today.plusDays(5)))
        reminders.rescheduleAll(now)
        val nine = LocalTime.of(9, 0)
        assertEquals(listOf(today.plusDays(3).atTime(nine), today.plusDays(5).atTime(nine)).map(::millis), alarms.scheduledAlarms.map { it.triggerAtMs }.sorted())
        reminders.markPaid(id, today = today)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test fun ringShowsAmountAndPaidButton() = runBlocking {
        val id = db.billDao().insert(bill(today.plusDays(2)))
        reminders.ring(id, now)
        val n = notes.allNotifications.single()
        assertEquals("LESCO · Rs 7,450", n.extras.getString("android.title"))
        assertTrue(n.extras.getCharSequence("android.text").toString().startsWith("Due in 2 days"))
        assertEquals("Mark paid", n.actions.single().title)
    }

    @Test fun overdueBillShowsTheLateAmount() = runBlocking {
        val id = db.billDao().insert(bill(today.minusDays(1)))
        reminders.ring(id, now)
        assertEquals("LESCO · Rs 8,195", notes.allNotifications.single().extras.getString("android.title"))
    }

    @Test fun paidBillsDoNotRing() = runBlocking {
        val id = db.billDao().insert(bill(today.plusDays(1)).copy(paidDate = today.toString()))
        reminders.ring(id, now)
        assertTrue(notes.allNotifications.isEmpty())
    }

    @Test fun payingAMonthlyBillAddsNextMonth() = runBlocking {
        val due = LocalDate.of(2027, 1, 31)
        val id = db.billDao().insert(bill(due, repeat = true))
        reminders.markPaid(id, today = LocalDate.of(2027, 1, 30))
        val paid = db.billDao().get(id)!!
        assertEquals("2027-01-30" to 7450L, paid.paidDate to paid.paidAmount)
        val next = db.billDao().observeUnpaid().first().single()
        assertEquals("2027-02-28", next.dueDate)
        assertEquals("2027-01", next.month) // month was 2026-12 -> next is 2027-01
        assertEquals(null, next.amount)
        // Paying twice does nothing more.
        reminders.markPaid(id, today = LocalDate.of(2027, 1, 30))
        assertEquals(1, db.billDao().observeUnpaid().first().size)
    }
}
