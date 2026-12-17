package com.lifeos.app.data.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lifeos.app.LifeOsApp
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.prefs.LanguageStore
import kotlinx.coroutines.runBlocking

/** The ringing notice for an incoming call, and the "on a call" notice of [CallService]. */
class CallNotices(private val context: Context, private val nameOf: suspend (String) -> String) : CallAlerts {
    companion object {
        const val RING_CHANNEL = "calls_ring"
        const val ONGOING_CHANNEL = "calls_ongoing"
        const val RING_ID = 7001
        const val ONGOING_ID = 7002
        const val ACTION_SHOW = "com.lifeos.app.CALL_SHOW"
        const val ACTION_ACCEPT = "com.lifeos.app.CALL_ACCEPT"
        const val ACTION_DECLINE = "com.lifeos.app.CALL_DECLINE"

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val t = LanguageStore.wrap(context)
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(RING_CHANNEL, t.getString(R.string.call_channel_ring), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
            nm.createNotificationChannel(NotificationChannel(ONGOING_CHANNEL, t.getString(R.string.call_channel_ongoing), NotificationManager.IMPORTANCE_LOW))
        }

        fun openApp(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
            context, action.hashCode(), Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun broadcast(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, action.hashCode(), Intent(context, CallActionReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun ring(peer: String, video: Boolean) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val t = LanguageStore.wrap(context)
        val name = runBlocking { nameOf(peer) }
        val n = NotificationCompat.Builder(context, RING_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(name)
            .setContentText(t.getString(if (video) R.string.call_incoming_video else R.string.call_incoming_voice))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(openApp(context, ACTION_SHOW), true)
            .setContentIntent(openApp(context, ACTION_SHOW))
            .addAction(0, t.getString(R.string.call_decline), broadcast(context, ACTION_DECLINE))
            .addAction(0, t.getString(R.string.call_accept), openApp(context, ACTION_ACCEPT))
            .build().apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { nm.notify(RING_ID, n) }
    }

    override fun stopRinging() { NotificationManagerCompat.from(context).cancel(RING_ID) }

    override fun inCall(peer: String, video: Boolean) {
        val i = Intent(context, CallService::class.java).putExtra(CallService.EXTRA_PEER, peer).putExtra(CallService.EXTRA_VIDEO, video)
        runCatching { ContextCompat.startForegroundService(context, i) }
    }

    override fun callOver() { context.stopService(Intent(context, CallService::class.java)) }
}

/** Keeps the microphone (and camera) working while the call screen is not in front. */
class CallService : Service() {
    companion object {
        const val EXTRA_PEER = "peer"
        const val EXTRA_VIDEO = "video"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as LifeOsApp).container
        val peer = intent?.getStringExtra(EXTRA_PEER).orEmpty()
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val t = LanguageStore.wrap(this)
        val name = runBlocking { container.database.chatDao().contact(peer)?.name ?: peer }
        val n = NotificationCompat.Builder(this, CallNotices.ONGOING_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(name)
            .setContentText(t.getString(if (video) R.string.call_on_video else R.string.call_on_voice))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(CallNotices.openApp(this, CallNotices.ACTION_SHOW))
            .addAction(0, t.getString(R.string.call_hang_up), CallNotices.broadcast(this, CallNotices.ACTION_DECLINE))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 30) {
            var tp = 0
            if (granted(android.Manifest.permission.RECORD_AUDIO)) tp = tp or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (video && granted(android.Manifest.permission.CAMERA)) tp = tp or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            tp
        } else 0
        val started = runCatching { ServiceCompat.startForeground(this, CallNotices.ONGOING_ID, n, type) }.isSuccess
        if (!started) stopSelf()
        return START_NOT_STICKY
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

/** Decline (while ringing) or Hang up (during a call) from a notification. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CallNotices.ACTION_DECLINE) (context.applicationContext as LifeOsApp).container.calls.hangup()
    }
}
