package com.lifeos.app.data.assistant

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifeos.app.domain.PhoneNotice

/**
 * Notification access, used only when the user asks the assistant "who called?" or "read my
 * messages". Nothing is kept or sent: the notifications shown right now are read and put into words.
 */
class PhoneNoticeListener : NotificationListenerService() {
    override fun onListenerConnected() { current = this }
    override fun onListenerDisconnected() { if (current === this) current = null }
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }

    companion object {
        @Volatile var current: PhoneNoticeListener? = null
    }
}

/** Where the assistant gets the phone's notifications (an interface so tests can give their own). */
interface NoticeSource {
    fun hasAccess(): Boolean
    /** Null when access is on but the system has not connected the listener yet. */
    fun current(): List<PhoneNotice>?
}

class AndroidNoticeSource(private val context: Context) : NoticeSource {
    override fun hasAccess() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    override fun current(): List<PhoneNotice>? {
        val l = PhoneNoticeListener.current
        if (l == null) {
            if (hasAccess()) runCatching { NotificationListenerService.requestRebind(ComponentName(context, PhoneNoticeListener::class.java)) }
            return null
        }
        return runCatching { l.activeNotifications.orEmpty().map(::toNotice) }.getOrNull()
    }

    private fun toNotice(s: StatusBarNotification): PhoneNotice {
        val n = s.notification
        val e = n.extras
        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val lines = style?.messages.orEmpty().map { (it.person?.name?.toString() ?: "") to (it.text?.toString() ?: "") }
        return PhoneNotice(
            pkg = s.packageName, app = appName(s.packageName), category = n.category,
            title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            lines = lines, atMillis = s.postTime, summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
        )
    }

    private fun appName(pkg: String): String = KNOWN[pkg] ?: runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private companion object {
        val KNOWN = mapOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business", "com.google.android.apps.messaging" to "Messages",
            "com.samsung.android.messaging" to "Messages", "org.telegram.messenger" to "Telegram", "com.facebook.orca" to "Messenger",
            "org.thoughtcrime.securesms" to "Signal", "com.imo.android.imoim" to "imo",
        )
    }
}
