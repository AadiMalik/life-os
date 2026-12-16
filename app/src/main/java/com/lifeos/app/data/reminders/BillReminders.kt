package com.lifeos.app.data.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.room.withTransaction
import com.lifeos.app.LifeOsApp
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.BillSlot
import com.lifeos.app.domain.Bills
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.ScanDates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

fun Bill.due(): LocalDate = LocalDate.parse(dueDate)

/**
 * Bill alerts: a few days before the due date and on the day, at 9:00, until the bill is paid.
 * Same pattern as dose and appointment alarms: every change goes through [rescheduleAll].
 */
class BillReminders(private val context: Context, private val db: () -> LifeOsDatabase) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val store = context.getSharedPreferences("bill_alarms", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)
    private val text: Context get() = LanguageStore.wrap(context)

    private fun canRingExactly() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    suspend fun rescheduleAll(now: LocalDateTime = LocalDateTime.now()) {
        val slots = db().billDao().unpaid().map { BillSlot(it.id, it.due(), false, it.remindDaysBefore) }
        val due = Bills.alerts(slots, now)
        val keep = due.map { Bills.requestCode(it.first.id, it.second) }.toSet()
        store.getStringSet(KEY, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in keep }.forEach { alarms.cancel(pending(it, -1)) }
        due.forEach { (slot, which, at) ->
            val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(Bills.requestCode(slot.id, which), slot.id)
            if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
        store.edit().putStringSet(KEY, keep.map(Int::toString).toSet()).apply()
    }

    suspend fun ring(id: Long, now: LocalDateTime = LocalDateTime.now()) {
        try {
            val b = db().billDao().get(id) ?: return
            if (b.paidDate != null || !notifications.areNotificationsEnabled()) return
            val t = text
            val today = now.toLocalDate()
            val days = Bills.daysBetween(today, b.due())
            val whenText = when {
                days < 0 -> t.resources.getQuantityString(R.plurals.bill_overdue_days, (-days).toInt(), (-days).toInt())
                days == 0L -> t.getString(R.string.bill_due_today)
                else -> t.resources.getQuantityString(R.plurals.bill_due_in, days.toInt(), days.toInt(), ScanDates.format(b.due()))
            }
            val amount = Bills.payable(b.amount, b.amountAfterDue, b.due(), today)
            val code = Bills.requestCode(b.id, 1)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_dose)
                .setContentTitle(listOfNotNull(b.title, amount?.let(Rupees::full)).joinToString(" · "))
                .setContentText(whenText)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .addAction(
                    0, t.getString(R.string.mark_paid),
                    PendingIntent.getBroadcast(
                        context, code - 1, Intent(context, BillAlarmReceiver::class.java).setAction(ACTION_PAID).putExtra(EXTRA_ID, b.id),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build()
            @Suppress("MissingPermission") // areNotificationsEnabled() is false without the permission
            notifications.notify(code, n)
        } finally {
            rescheduleAll(now)
        }
    }

    /**
     * Marks a bill paid today (amount: what was payable today unless given) and, for a monthly
     * bill, adds next month's one with the same company, reference and reminder.
     */
    suspend fun markPaid(id: Long, paidAmount: Long? = null, today: LocalDate = LocalDate.now()) {
        val database = db()
        database.withTransaction {
            val b = database.billDao().get(id) ?: return@withTransaction
            if (b.paidDate != null) return@withTransaction
            database.billDao().update(b.copy(paidDate = today.toString(), paidAmount = paidAmount ?: Bills.payable(b.amount, b.amountAfterDue, b.due(), today)))
            if (b.repeatMonthly) {
                val (nextDue, nextMonth) = Bills.nextMonth(b.due(), b.month?.let(YearMonth::parse))
                database.billDao().insert(
                    b.copy(id = 0, amount = null, amountAfterDue = null, dueDate = nextDue.toString(), month = nextMonth?.toString(), paidDate = null, paidAmount = null, addedAtMillis = System.currentTimeMillis()),
                )
            }
        }
        notifications.cancel(Bills.requestCode(id, 1))
        rescheduleAll()
    }

    suspend fun markUnpaid(id: Long) {
        val b = db().billDao().get(id) ?: return
        db().billDao().update(b.copy(paidDate = null, paidAmount = null))
        rescheduleAll()
    }

    private fun pending(code: Int, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, BillAlarmReceiver::class.java).setAction(ACTION_RING).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "bills"
        const val ACTION_RING = "com.lifeos.app.BILL_RING"
        const val ACTION_PAID = "com.lifeos.app.BILL_PAID"
        const val EXTRA_ID = "id"
        private const val KEY = "codes"

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.bill_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = t.getString(R.string.bill_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class BillAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(BillReminders.EXTRA_ID, -1)
        if (id < 0) return
        val reminders = (context.applicationContext as LifeOsApp).container.billReminders
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (intent.action == BillReminders.ACTION_PAID) reminders.markPaid(id) else reminders.ring(id)
            } finally { done.finish() }
        }
    }
}
