package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.chat.ChatApi
import com.lifeos.app.data.chat.ChatEngine
import com.lifeos.app.data.chat.Outgoing
import com.lifeos.app.data.chat.PublicKey
import com.lifeos.app.data.chat.SignedKey
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.chat.MessageStatus
import com.lifeos.app.domain.chat.PreKeyBundle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two phones and a stand-in for the server's key directory and relay. */
@RunWith(RobolectricTestRunner::class)
class ChatEngineTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private class Directory {
        class Entry(val reg: Int, val identity: String, val spk: SignedKey, val otks: ArrayDeque<PublicKey>)
        val users = mutableMapOf<String, Entry>()
        /** What the relay holds: (to, from, body). */
        val relay = mutableListOf<Triple<String, String, String>>()

        fun api(uid: String) = object : ChatApi {
            override suspend fun oneTimeKeyCount() = users[uid]?.otks?.size ?: 0
            override suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>) {
                users[uid] = Entry(registrationId, identityKey, signedPreKey, ArrayDeque(oneTime))
            }
            override suspend fun addOneTimeKeys(keys: List<PublicKey>) { users[uid]!!.otks.addAll(keys) }
            override suspend fun bundle(uid: String): PreKeyBundle? {
                val e = users[uid] ?: return null
                val otk = e.otks.removeFirstOrNull()
                return PreKeyBundle(e.reg, ChatEngine.dec(e.identity), e.spk.id, ChatEngine.dec(e.spk.key), ChatEngine.dec(e.spk.signature), otk?.id, otk?.key?.let(ChatEngine::dec))
            }
        }

        fun out(from: String, online: Boolean = true) = Outgoing { _, to, body -> if (online) relay += Triple(to, from, body); online }

        suspend fun deliver(to: String, engine: ChatEngine) {
            val mine = relay.filter { it.first == to }
            relay.removeAll(mine)
            mine.forEach { assertTrue(engine.receive(it.second, it.third)) }
        }
    }

    private lateinit var dbA: LifeOsDatabase
    private lateinit var dbB: LifeOsDatabase
    private val dir = Directory()
    private lateinit var a: ChatEngine
    private lateinit var b: ChatEngine

    @Before fun setUp() {
        dbA = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        dbB = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        a = ChatEngine(dbA, dir.api("ayesha"))
        b = ChatEngine(dbB, dir.api("bilal"))
    }

    @After fun tearDown() { dbA.close(); dbB.close() }

    private suspend fun texts(db: LifeOsDatabase, peer: String) = db.chatDao().observeThread(peer).first().map { (if (it.fromMe) "me: " else "them: ") + it.text }

    @Test fun twoPhonesTalk() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        assertEquals(ChatEngine.ONE_TIME_BATCH, dir.users["bilal"]!!.otks.size)

        a.sendText("bilal", "Assalam o alaikum")
        a.sendText("bilal", "Kal milte hain?")
        a.flush(dir.out("ayesha"))
        assertEquals(2, dir.relay.size)
        // The server only ever sees ciphertext.
        assertTrue(dir.relay.none { String(ChatEngine.dec(it.third)).contains("Assalam") })
        a.onSent(dbA.chatDao().observeThread("bilal").first().first().clientId)

        dir.deliver("bilal", b)
        assertEquals(listOf("them: Assalam o alaikum", "them: Kal milte hain?"), texts(dbB, "ayesha"))
        assertEquals(ChatEngine.ONE_TIME_BATCH - 1, dir.users["bilal"]!!.otks.size) // one one-time key used

        b.sendText("ayesha", "Ji, InshaAllah")
        b.flush(dir.out("bilal"))
        dir.deliver("ayesha", a)
        assertEquals(listOf("me: Assalam o alaikum", "me: Kal milte hain?", "them: Ji, InshaAllah"), texts(dbA, "bilal"))
        assertEquals(listOf(MessageStatus.Sent.name, MessageStatus.Sending.name, MessageStatus.Received.name), dbA.chatDao().observeThread("bilal").first().map { it.status })

        val threads = dbA.chatDao().observeThreads().first()
        assertEquals(1, threads.single().unread)
        dbA.chatDao().markRead("bilal", 1)
        assertEquals(0, dbA.chatDao().observeThreads().first().single().unread)
    }

    @Test fun offlineMessagesWaitAndAreNotDuplicated() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        a.sendText("bilal", "one")
        a.flush(dir.out("ayesha", online = false))
        assertEquals(MessageStatus.Queued.name, dbA.chatDao().queued().single().status)
        a.flush(dir.out("ayesha"))
        // Lost connection before the server confirmed: sent again with the same id.
        a.reconnected()
        a.flush(dir.out("ayesha"))
        dir.deliver("bilal", b)
        assertEquals(listOf("them: one"), texts(dbB, "ayesha"))
    }

    @Test fun someoneNotOnChatYetFails() = runBlocking {
        a.ensureKeys()
        a.sendText("nobody", "hello?")
        a.flush(dir.out("ayesha"))
        assertEquals(MessageStatus.Failed.name, dbA.chatDao().observeThread("nobody").first().single().status)
    }

    @Test fun garbageIsAckedAndShownAsUnreadable() = runBlocking {
        b.ensureKeys()
        assertTrue(b.receive("mallory", ChatEngine.enc(byteArrayOf(1, 2, 3, 4))))
        assertEquals("undecryptable", dbB.chatDao().observeThread("mallory").first().single().kind)
    }

    @Test fun oneTimeKeysAreToppedUp() = runBlocking {
        b.ensureKeys()
        repeat(40) { dir.api("x").bundle("bilal") }
        b.ensureKeys()
        assertEquals(ChatEngine.ONE_TIME_BATCH + 10, dir.users["bilal"]!!.otks.size)
    }
}
