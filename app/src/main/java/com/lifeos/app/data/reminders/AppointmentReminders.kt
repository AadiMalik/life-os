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
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.AppointmentSlot
import com.lifeos.app.domain.Appointments
import com.lifeos.app.domain.MedicineSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun Appointment.at(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(atMillis), ZoneId.systemDefault())

/**
 * One alarm per open appointment, at its "remind me before" time. Like dose alarms, every change
 * goes through [rescheduleAll]: app open, appointment edits, a ringing alarm, reboot.
 */
class AppointmentReminders(private val context: Context, private val db: () -> LifeOsDatabase) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val store = context.getSharedPreferences("appointment_alarms", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)
    private val text: Context get() = LanguageStore.wrap(context)

    private fun canRingExactly() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    suspend fun rescheduleAll(now: LocalDateTime = LocalDateTime.now()) {
        val slots = db().appointmentDao().open().map { AppointmentSlot(it.id, it.at(), it.remindBefore, it.done) }
        val due = Appointments.reminders(slots, now)
        val keep = due.map { Appointments.requestCode(it.first.id) }.toSet()
        store.getStringSet(KEY, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in keep }.forEach { alarms.cancel(pending(it, -1)) }
        due.forEach { (slot, at) ->
            val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(Appointments.requestCode(slot.id), slot.id)
            if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
        store.edit().putStringSet(KEY, keep.map(Int::toString).toSet()).apply()
    }

    suspend fun ring(id: Long, now: LocalDateTime = LocalDateTime.now()) {
        try {
            val a = db().appointmentDao().get(id) ?: return
            if (a.done || a.at().isBefore(now.minusHours(1))) return
            if (!notifications.areNotificationsEnabled()) return
            val who = db().familyDao().get(a.memberId)?.name ?: ""
            val t = text
            val day = when (a.at().toLocalDate()) {
                LocalDate.now() -> t.getString(R.string.today)
                LocalDate.now().plusDays(1) -> t.getString(R.string.tomorrow)
                else -> a.at().format(DateTimeFormatter.ofPattern("EEE d MMM", t.resources.configuration.locales[0]))
            }
            val body = listOf("$day ${MedicineSchedule.format(a.at().toLocalTime())}", a.place).filter { it.isNotBlank() }.joinToString(" · ")
            val code = Appointments.requestCode(a.id)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_dose)
                .setContentTitle(if (who.isBlank()) a.title else t.getString(R.string.dose_notif_title, who, a.title))
                .setContentText(body)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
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

    private fun pending(code: Int, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, AppointmentAlarmReceiver::class.java).setAction(ACTION).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "appointments"
        const val ACTION = "com.lifeos.app.APPOINTMENT_RING"
        const val EXTRA_ID = "id"
        private const val KEY = "codes"

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.appointment_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = t.getString(R.string.appointment_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class AppointmentAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AppointmentReminders.EXTRA_ID, -1)
        if (id < 0) return
        val reminders = (context.applicationContext as LifeOsApp).container.appointmentReminders
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { reminders.ring(id) } finally { done.finish() }
        }
    }
}
