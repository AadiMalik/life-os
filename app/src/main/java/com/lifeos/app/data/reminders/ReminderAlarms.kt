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
import com.lifeos.app.LifeOsApp
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Reminder
import com.lifeos.app.data.db.ReminderDone
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.MedicineSchedule
import com.lifeos.app.domain.ReminderPlan
import com.lifeos.app.domain.ReminderRule
import com.lifeos.app.domain.Repeat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

fun Reminder.rule(): ReminderRule? {
    val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return null
    return ReminderRule(
        start, time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }, Repeat.fromKey(repeat),
        untilDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )
}

/** One alarm per reminder, at its next time; a ringing reminder sets the following one. */
class ReminderAlarms(private val context: Context, private val db: () -> LifeOsDatabase) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val store = context.getSharedPreferences("reminder_alarms", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)

    private fun canRingExactly() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    suspend fun rescheduleAll(now: LocalDateTime = LocalDateTime.now()) {
        val dao = db().reminderDao()
        val due = dao.all().mapNotNull { r ->
            val rule = r.rule() ?: return@mapNotNull null
            val done = dao.doneDates(r.id).mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
            ReminderPlan.next(rule, now, done = done)?.let { r.id to it }
        }
        val keep = due.map { code(it.first) }.toSet()
        store.getStringSet(KEY, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in keep }.forEach { alarms.cancel(pending(it, -1, "")) }
        due.forEach { (id, at) ->
            val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(code(id), id, at.toLocalDate().toString())
            if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
        store.edit().putStringSet(KEY, keep.map(Int::toString).toSet()).apply()
    }

    suspend fun ring(id: Long, date: String, now: LocalDateTime = LocalDateTime.now()) {
        try {
            val r = db().reminderDao().get(id) ?: return
            if (!notifications.areNotificationsEnabled()) return
            val t = LanguageStore.wrap(context)
            val body = listOfNotNull(r.time?.let { runCatching { MedicineSchedule.format(LocalTime.parse(it)) }.getOrNull() }, r.note.takeIf { it.isNotBlank() }).joinToString(" · ")
            val code = code(id)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_dose)
                .setContentTitle(r.title)
                .setContentText(body.ifBlank { t.getString(R.string.reminder_channel) })
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .addAction(
                    0, t.getString(R.string.reminder_done_action),
                    PendingIntent.getBroadcast(
                        context, code + 1, Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, id).putExtra(EXTRA_DATE, date),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                .build()
            @Suppress("MissingPermission") // areNotificationsEnabled() is false without the permission
            notifications.notify(code, n)
        } finally {
            // Ring the next one a minute on, so this one is not set again.
            rescheduleAll(now.plusMinutes(1))
        }
    }

    suspend fun markDone(id: Long, date: String) {
        db().reminderDao().markDone(ReminderDone(id, date))
        notifications.cancel(code(id))
        rescheduleAll()
    }

    private fun pending(code: Int, id: Long, date: String): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION).putExtra(EXTRA_ID, id).putExtra(EXTRA_DATE, date),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "reminders"
        const val ACTION = "com.lifeos.app.REMINDER_RING"
        const val ACTION_DONE = "com.lifeos.app.REMINDER_DONE"
        const val EXTRA_ID = "id"
        const val EXTRA_DATE = "date"
        private const val KEY = "codes"

        /** Notification / alarm ids above the appointment ones (two per reminder: ring and "Done"). */
        fun code(id: Long): Int = 2_100_000_000 + (id % 20_000_000).toInt() * 2

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = t.getString(R.string.reminder_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ReminderAlarms.EXTRA_ID, -1)
        val date = intent.getStringExtra(ReminderAlarms.EXTRA_DATE).orEmpty()
        if (id < 0) return
        val alarms = (context.applicationContext as LifeOsApp).container.reminderAlarms
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (intent.action == ReminderAlarms.ACTION_DONE) alarms.markDone(id, date.ifBlank { LocalDate.now().toString() })
                else alarms.ring(id, date)
            } finally { done.finish() }
        }
    }
}
