package com.lifeos.app.data.emergency

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.Emergency

/**
 * A quiet, ongoing notification that shows a member's emergency card on the lock screen, so a
 * stranger or a rescuer can see the blood group, allergies, medicines and whom to call without
 * unlocking the phone. Its text is English on purpose: it is written for whoever finds the phone.
 */
class EmergencyCard(private val context: Context, private val store: EmergencyStore, private val db: () -> LifeOsDatabase) {
    private val notifications = NotificationManagerCompat.from(context)

    /** Shows, updates or removes the card to match the saved setting. */
    suspend fun refresh() {
        val id = store.lockScreenMemberId
        val member = id?.let { db().familyDao().get(it) }
        if (member == null || !notifications.areNotificationsEnabled()) { notifications.cancel(NOTIFICATION_ID); return }
        val meds = db().medicineDao().allActive().filter { it.memberId == member.id }.map { "${it.name} ${it.dose}".trim() }
        val lines = Emergency.lockScreenLines(member.name, member.bloodGroup, member.allergies, member.conditions, meds, store.contacts.value)
        val title = "Emergency info: ${member.name}"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title).also { s -> lines.forEach { s.addLine(it) } }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_dose)
            .setContentTitle(title)
            .setContentText(lines.joinToString(" · "))
            .setStyle(style)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, NOTIFICATION_ID, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        @Suppress("MissingPermission") // areNotificationsEnabled() is false without the permission
        notifications.notify(NOTIFICATION_ID, n)
    }

    companion object {
        const val CHANNEL = "emergency_card"
        const val NOTIFICATION_ID = 1_499_999_999

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.emergency_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = t.getString(R.string.emergency_channel_body)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
