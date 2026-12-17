package com.lifeos.app.data

import android.app.Application
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.chat.ChatNotifier
import com.lifeos.app.data.chat.ChatPresence
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.ChatGroup
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.LifeOsDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ChatNotifierTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private val presence = ChatPresence()
    private var locked = false
    private lateinit var notifier: ChatNotifier
    private val nm get() = app.getSystemService(NotificationManager::class.java)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        ChatNotifier.createChannel(app)
        notifier = ChatNotifier(app, { db }, presence) { locked }
        runBlocking {
            db.chatDao().saveContact(ChatContact("kamran", "Dr. Kamran", null, 0))
            db.chatDao().saveContact(ChatContact("sara", "Sara", null, 0))
            db.chatDao().saveGroup(ChatGroup("f".repeat(32), "Family", "me,sara", 0))
        }
    }

    @After fun tearDown() = db.close()

    private suspend fun incoming(peer: String, text: String, n: Int, sender: String? = null, media: String? = null): ChatMessage {
        val m = ChatMessage(clientId = "c$n", peer = peer, fromMe = false, text = text, status = "Received", atMillis = n.toLong(), sender = sender, mediaType = media, durationMs = if (media == "Voice") 24_000 else null)
        db.chatDao().insertMessage(m)
        notifier.onIncoming(m)
        return m
    }

    private fun posted() = shadowOf(nm).allNotifications

    @Test fun showsSenderAndTextDecryptedOnThePhone() = runBlocking {
        incoming("kamran", "Report theek hai", 1)
        incoming("kamran", "", 2, media = "Voice")
        val n = posted().single()
        assertEquals("Dr. Kamran", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals("🎤 Voice message · 0:24", n.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertEquals(listOf("Report theek hai", "🎤 Voice message · 0:24"), n.extras.getCharSequenceArray(NotificationCompat.EXTRA_TEXT_LINES)!!.map { it.toString() })
        assertEquals(ChatNotifier.CHANNEL, n.channelId)
        assertTrue(n.publicVersion != null) // lock screen shows only "New message"
    }

    @Test fun groupMessagesNameTheSender() = runBlocking {
        incoming("g:" + "f".repeat(32), "Eid kab hai?", 1, sender = "sara")
        val n = posted().single()
        assertEquals("Family", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals("Sara: Eid kab hai?", n.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
    }

    @Test fun appLockHidesTheText() = runBlocking {
        locked = true
        incoming("kamran", "secret", 1)
        val n = posted().single()
        assertEquals("New message", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals(null, n.extras.getCharSequence(NotificationCompat.EXTRA_TEXT))
    }

    @Test fun theOpenChatDoesNotRingAndReadOnesGoAway() = runBlocking {
        presence.foreground = true
        presence.openThread = "kamran"
        incoming("kamran", "hi", 1)
        assertTrue(posted().isEmpty())
        presence.openThread = null
        incoming("kamran", "again", 2)
        assertEquals(1, posted().size)
        notifier.cancel("kamran")
        assertTrue(posted().isEmpty())
    }
}
