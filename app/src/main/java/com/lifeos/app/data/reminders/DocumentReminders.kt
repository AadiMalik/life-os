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
import com.lifeos.app.data.db.SavedDocument
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.DocSlot
import com.lifeos.app.domain.Documents
import com.lifeos.app.domain.ScanDates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

fun SavedDocument.expiry(): LocalDate? = expiryDate?.let(LocalDate::parse)

/**
 * Expiry alerts for documents: the chosen number of days before, a last call a week before,
 * and on the day, at 9:00. Same pattern as bills: every change goes through [rescheduleAll].
 */
class DocumentReminders(private val context: Context, private val db: () -> LifeOsDatabase) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val store = context.getSharedPreferences("document_alarms", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)

    private fun canRingExactly() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    suspend fun rescheduleAll(now: LocalDateTime = LocalDateTime.now()) {
        val slots = db().documentDao().withExpiry().map { DocSlot(it.id, it.expiry()!!, it.remindDaysBefore) }
        val due = Documents.alerts(slots, now)
        val keep = due.map { Documents.requestCode(it.first.id, it.second) }.toSet()
        store.getStringSet(KEY, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in keep }.forEach { alarms.cancel(pending(it, -1)) }
        due.forEach { (slot, which, at) ->
            val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(Documents.requestCode(slot.id, which), slot.id)
            if (canRingExactly()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
        store.edit().putStringSet(KEY, keep.map(Int::toString).toSet()).apply()
    }

    suspend fun ring(id: Long, now: LocalDateTime = LocalDateTime.now()) {
        try {
            val d = db().documentDao().get(id) ?: return
            val expiry = d.expiry() ?: return
            if (!notifications.areNotificationsEnabled()) return
            val t = LanguageStore.wrap(context)
            val days = Documents.daysLeft(expiry, now.toLocalDate())
            val text = when {
                days < 0 -> t.getString(R.string.doc_expired_on, ScanDates.format(expiry))
                days == 0L -> t.getString(R.string.doc_expires_today)
                else -> t.resources.getQuantityString(R.plurals.doc_expires_in, days.toInt(), days.toInt(), ScanDates.format(expiry))
            }
            val code = Documents.requestCode(d.id, 1)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_dose)
                .setContentTitle(listOf(d.title, d.holder).filter { it.isNotBlank() }.joinToString(" · "))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\n" + t.getString(R.string.doc_renew_hint)))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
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
        context, code, Intent(context, DocumentAlarmReceiver::class.java).setAction(ACTION_RING).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "documents"
        const val ACTION_RING = "com.lifeos.app.DOCUMENT_RING"
        const val EXTRA_ID = "id"
        private const val KEY = "codes"

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.doc_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = t.getString(R.string.doc_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class DocumentAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(DocumentReminders.EXTRA_ID, -1)
        if (id < 0) return
        val reminders = (context.applicationContext as LifeOsApp).container.documentReminders
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { reminders.ring(id) } finally { done.finish() }
        }
    }
}
