package com.lifeos.app.data.chat

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.lifeos.app.LifeOsApp
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.prefs.LanguageStore
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.MediaType
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/** What the user is looking at, so a message for the open screen does not also ring. */
class ChatPresence {
    @Volatile var foreground = false
    @Volatile var openThread: String? = null
}

/**
 * Shows new chat messages as notifications. The text is decrypted on the phone; the push that
 * woke the phone carried none of it. With the app lock on, only "New message" is shown.
 */
class ChatNotifier(
    private val context: Context,
    private val db: () -> LifeOsDatabase,
    private val presence: ChatPresence,
    private val hideContent: () -> Boolean,
) {
    suspend fun onIncoming(m: ChatMessage) {
        if (presence.foreground && presence.openThread == m.peer) return // already on screen
        show(m.peer)
    }

    private suspend fun show(peer: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val dao = db().chatDao()
        val unread = dao.unreadForNotice(peer)
        if (unread.isEmpty()) return
        val t = LanguageStore.wrap(context)
        val group = ChatEngine.groupId(peer)?.let { dao.group(it) }
        val title = group?.name ?: dao.contact(peer)?.name ?: peer
        val lines = unread.reversed().map { m ->
            val body = when (MediaType.fromName(m.mediaType)) {
                null -> if (m.kind == "undecryptable") t.getString(R.string.chat_undecryptable) else m.text
                MediaType.Photo -> t.getString(R.string.chat_photo)
                MediaType.Video -> t.getString(R.string.chat_video)
                MediaType.Voice -> t.getString(R.string.chat_voice) + (m.durationMs?.let { " · " + ChatText.duration(it) } ?: "")
                MediaType.File -> t.getString(R.string.chat_file, m.fileName.orEmpty())
            }
            val who = m.sender?.let { dao.contact(it)?.name ?: it }
            if (who != null) "$who: $body" else body
        }
        val hidden = hideContent()
        val open = PendingIntent.getActivity(
            context, peer.hashCode(),
            Intent(context, MainActivity::class.java).putExtra(EXTRA_PEER, peer).setAction(ACTION_OPEN_CHAT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val private = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(t.getString(R.string.chat_new_message)).build()
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setNumber(unread.size)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(private)
        if (hidden) b.setContentTitle(t.getString(R.string.chat_new_message))
        else {
            b.setContentTitle(title).setContentText(lines.last())
            b.setStyle(NotificationCompat.InboxStyle().also { s -> lines.takeLast(6).forEach(s::addLine) }.setBigContentTitle(title))
        }
        try { nm.notify(TAG, peer.hashCode(), b.build()) } catch (_: SecurityException) { }
    }

    fun cancel(peer: String) = NotificationManagerCompat.from(context).cancel(TAG, peer.hashCode())

    companion object {
        const val CHANNEL = "chat"
        const val TAG = "chat"
        const val EXTRA_PEER = "open_chat"
        const val ACTION_OPEN_CHAT = "com.lifeos.app.OPEN_CHAT"

        fun createChannel(context: Context) {
            val t = LanguageStore.wrap(context)
            val channel = NotificationChannel(CHANNEL, t.getString(R.string.chat_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = t.getString(R.string.chat_channel_body) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

/** Sends this phone's FCM token to the chat server (once per app run, and when it changes). */
class PushTokens(private val api: ChatBackend) {
    @Volatile private var sent: String? = null

    suspend fun sync(fresh: String? = null) {
        val token = fresh ?: runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull() ?: return
        if (token == sent) return
        runCatching { api.setPushToken(token) }.onSuccess { sent = token }
    }
}

/**
 * The server's content-free "wake" push: connect for a few seconds, fetch and store what waits
 * (which shows the notifications), then disconnect again if the app is still closed.
 */
class LifeOsMessagingService : FirebaseMessagingService() {
    private val container get() = (application as LifeOsApp).container

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "wake") return
        runBlocking { container.chat.fetchNow() }
        if (!container.chatPresence.foreground) container.chat.stop()
    }

    override fun onNewToken(token: String) {
        runBlocking { container.pushTokens.sync(token) }
    }
}
