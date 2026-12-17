package com.lifeos.app.data

import kotlinx.coroutines.async
import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.chat.ChatApi
import com.lifeos.app.data.chat.ChatEngine
import com.lifeos.app.data.chat.Outgoing
import com.lifeos.app.data.chat.PublicKey
import com.lifeos.app.data.chat.SignedKey
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.chat.MediaType
import com.lifeos.app.domain.chat.MessageStatus
import com.lifeos.app.domain.chat.PreKeyBundle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        /** What the server's media folder holds (sealed bytes only). */
        val media = mutableMapOf<String, ByteArray>()
        var mediaOnline = true

        fun api(uid: String) = object : ChatApi {
            override suspend fun oneTimeKeyCount() = users[uid]?.otks?.size ?: 0
            override suspend fun putKeys(registrationId: Int, identityKey: String, signedPreKey: SignedKey, oneTime: List<PublicKey>) {
                users[uid] = Entry(registrationId, identityKey, signedPreKey, ArrayDeque(oneTime))
            }
            override suspend fun addOneTimeKeys(keys: List<PublicKey>) { users[uid]!!.otks.addAll(keys) }
            override suspend fun uploadMedia(sealed: ByteArray): String {
                if (!mediaOnline) throw java.io.IOException("offline")
                return java.util.UUID.randomUUID().toString().also { media[it] = sealed }
            }
            override suspend fun downloadMedia(id: String): ByteArray? {
                if (!mediaOnline) throw java.io.IOException("offline")
                return media[id]
            }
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

    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()
    private lateinit var dbA: LifeOsDatabase
    private lateinit var dbB: LifeOsDatabase
    private val dir = Directory()
    private lateinit var a: ChatEngine
    private lateinit var b: ChatEngine
    private lateinit var dbC: LifeOsDatabase
    private lateinit var c: ChatEngine

    @Before fun setUp() {
        dbA = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        dbB = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        dbC = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        a = ChatEngine(dbA, dir.api("ayesha"), RecordFiles(tmp.newFolder("a")) { null }, { "ayesha" })
        b = ChatEngine(dbB, dir.api("bilal"), RecordFiles(tmp.newFolder("b")) { RecordFiles.keyFromPassphrase("k") }, { "bilal" })
        c = ChatEngine(dbC, dir.api("sara"), RecordFiles(tmp.newFolder("c")) { null }, { "sara" })
    }

    @After fun tearDown() { dbA.close(); dbB.close(); dbC.close() }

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
        assertEquals("undecryptable", dbB.chatDao().observeThread("mallory").first().first { !it.fromMe }.kind)
    }

    private suspend fun allSent(db: LifeOsDatabase, engine: ChatEngine, peer: String) =
        db.chatDao().observeThread(peer).first().filter { it.fromMe && it.status == MessageStatus.Sending.name }.forEach { engine.onSent(it.clientId) }

    @Test fun afterAReinstallMissedMessagesAreSentAgain() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        a.sendText("bilal", "one"); a.flush(dir.out("ayesha")); allSent(dbA, a, "bilal")
        dir.deliver("bilal", b)
        b.sendText("ayesha", "two"); b.flush(dir.out("bilal"))
        dir.deliver("ayesha", a)

        // Bilal reinstalls: new keys, no sessions. Ayesha still writes on the old session.
        val dbB2 = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        try {
            val b2 = ChatEngine(dbB2, dir.api("bilal"), RecordFiles(tmp.newFolder("b2")) { null }, { "bilal" })
            b2.ensureKeys()
            a.sendText("bilal", "three"); a.sendText("bilal", "four"); a.flush(dir.out("ayesha")); allSent(dbA, a, "bilal")
            dir.deliver("bilal", b2)
            val asked = dbB2.chatDao().observeThread("ayesha").first()
            assertEquals(listOf("undecryptable", "undecryptable"), asked.filter { !it.fromMe }.map { it.kind })
            assertEquals(1, asked.count { it.fromMe && it.text == ChatEngine.RESEND_ASKED }) // asked once, not per message

            b2.flush(dir.out("bilal"))
            dir.deliver("ayesha", a)
            // Ayesha sees the new key and sends everything again on a new session; nothing shows twice.
            assertTrue(dbA.chatDao().observeThread("bilal").first().any { it.kind == "notice" && it.text == "security_changed" })
            assertEquals(3, dbA.chatDao().queued().size)
            a.flush(dir.out("ayesha"))
            dir.deliver("bilal", b2)
            assertEquals(listOf("them: one", "them: three", "them: four"), dbB2.chatDao().observeThread("ayesha").first().filter { it.kind == "text" && !it.fromMe }.map { "them: " + it.text })

            // And they can carry on both ways.
            b2.sendText("ayesha", "back"); b2.flush(dir.out("bilal")); dir.deliver("ayesha", a)
            assertEquals("back", dbA.chatDao().observeThread("bilal").first().last().text)
        } finally { dbB2.close() }
    }

    @Test fun oneTimeKeysAreToppedUp() = runBlocking {
        b.ensureKeys()
        repeat(40) { dir.api("x").bundle("bilal") }
        b.ensureKeys()
        assertEquals(ChatEngine.ONE_TIME_BATCH + 10, dir.users["bilal"]!!.otks.size)
    }

    @Test fun photoGoesSealedAndOpensOnTheOtherPhone() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        val photo = ByteArray(5000) { (it % 251).toByte() }
        dir.mediaOnline = false
        a.sendMedia("bilal", MediaType.Photo, photo, "image/jpeg", "eid.jpg", caption = "Eid dinner")
        a.flush(dir.out("ayesha"))
        // No internet for the upload: nothing sent, still queued, nothing uploaded.
        assertEquals(0, dir.relay.size)
        assertEquals(MessageStatus.Queued.name, dbA.chatDao().queued().single().status)

        dir.mediaOnline = true
        a.flush(dir.out("ayesha"))
        assertEquals(1, dir.media.size)
        val sealed = dir.media.values.single()
        assertTrue(sealed.size > photo.size)
        assertTrue(!sealed.toList().windowed(32).contains(photo.take(32))) // server cannot read it

        // Lost connection before "sent": resent with the same upload, not a second one.
        a.reconnected(); a.flush(dir.out("ayesha"))
        assertEquals(1, dir.media.size)

        dir.deliver("bilal", b)
        val got = dbB.chatDao().observeThread("ayesha").first().single()
        assertEquals("Photo", got.mediaType)
        assertEquals("Eid dinner", got.text)
        assertEquals("eid.jpg", got.fileName)
        assertEquals(null, got.localFile)
        b.autoDownload()
        val opened = dbB.chatDao().message(got.id)!!
        assertTrue(b.fileBytes(opened)!!.contentEquals(photo))
        assertEquals("Photo", dbB.chatDao().observeThreads().first().single().lastMedia)
    }

    @Test fun bigFilesWaitForATapAndExpiredOnesAreMarkedGone() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        a.sendMedia("bilal", MediaType.Video, ByteArray(100) { 7 }, "video/mp4", "clip.mp4", durationMs = 4000)
        a.sendMedia("bilal", MediaType.File, ByteArray(10) { 1 }, "application/pdf", "report.pdf")
        a.flush(dir.out("ayesha"))
        dir.deliver("bilal", b)
        b.autoDownload()
        val (video, file) = dbB.chatDao().observeThread("ayesha").first()
        assertEquals(null, dbB.chatDao().message(video.id)!!.localFile) // videos wait for a tap
        assertEquals(4000L, video.durationMs)
        assertTrue(b.download(video.id))
        assertTrue(dbB.chatDao().message(video.id)!!.localFile != null)

        dir.media.clear() // the server's 7 days are over
        assertTrue(!b.download(file.id))
        assertTrue(dbB.chatDao().message(file.id)!!.mediaGone)
    }

    private suspend fun lines(db: LifeOsDatabase, peer: String) = db.chatDao().observeThread(peer).first().map {
        (if (it.fromMe) "me" else it.sender ?: "?") + ": " + (if (it.kind == "notice") "[" + it.text + "]" else it.text)
    }

    @Test fun groupMessagesGoToEveryMember() = runBlocking {
        a.ensureKeys(); b.ensureKeys(); c.ensureKeys()
        val g = a.createGroup("Family", listOf("bilal", "sara"))
        a.sendText(g, "Eid par sab aa rahe hain?")
        a.flush(dir.out("ayesha"))
        // One encrypted copy for each other member, nothing for herself.
        assertEquals(listOf("bilal", "bilal", "sara", "sara"), dir.relay.map { it.first }.sorted())
        val id = dbA.chatDao().observeThread(g).first().last().clientId
        assertEquals(MessageStatus.Sending.name, dbA.chatDao().mine(id)!!.status)
        a.onSent(id + "_0")
        assertEquals(MessageStatus.Sending.name, dbA.chatDao().mine(id)!!.status) // still waiting for Sara's copy
        a.onSent(id + "_1")
        assertEquals(MessageStatus.Sent.name, dbA.chatDao().mine(id)!!.status)

        dir.deliver("bilal", b); dir.deliver("sara", c)
        assertEquals(listOf("ayesha: [group_created]", "ayesha: Eid par sab aa rahe hain?"), lines(dbB, g))
        assertEquals("Family", dbC.chatDao().group(ChatEngine.groupId(g)!!)!!.name)
        assertEquals("Family", dbC.chatDao().observeThreads().first().single().name)

        c.sendText(g, "Ji, InshaAllah")
        c.flush(dir.out("sara"))
        dir.deliver("ayesha", a); dir.deliver("bilal", b)
        assertEquals("sara: Ji, InshaAllah", lines(dbA, g).last())
        assertEquals("sara: Ji, InshaAllah", lines(dbB, g).last())
        assertEquals("sara", dbB.chatDao().observeThreads().first().first { it.peer == g }.lastSender)

        // Bilal leaves: the others stop sending to him.
        b.leaveGroup(ChatEngine.groupId(g)!!)
        b.flush(dir.out("bilal"))
        dir.deliver("ayesha", a); dir.deliver("sara", c)
        assertEquals("bilal: [group_left]", lines(dbA, g).last())
        assertEquals(listOf("ayesha", "sara"), dbA.chatDao().group(ChatEngine.groupId(g)!!)!!.memberList())
        assertTrue(dbB.chatDao().group(ChatEngine.groupId(g)!!)!!.left)
        a.sendText(g, "Theek hai")
        a.flush(dir.out("ayesha"))
        assertEquals(listOf("sara"), dir.relay.map { it.first })
    }

    @Test fun strangersCannotWriteIntoAGroup() = runBlocking {
        a.ensureKeys(); b.ensureKeys(); c.ensureKeys()
        val g = a.createGroup("Doctors", listOf("bilal"))
        a.flush(dir.out("ayesha"))
        dir.deliver("bilal", b)
        // Sara forges a message claiming to be in Ayesha's group.
        val gid = ChatEngine.groupId(g)!!
        dbC.chatDao().saveGroup(com.lifeos.app.data.db.ChatGroup(gid, "Doctors", "ayesha,bilal,sara", 0))
        c.sendText(g, "spam")
        c.flush(dir.out("sara"))
        dir.deliver("bilal", b)
        assertEquals(listOf("ayesha: [group_created]"), lines(dbB, g))
        assertEquals(listOf("ayesha", "bilal"), dbB.chatDao().group(gid)!!.memberList())
    }

    @Test fun groupCopiesWaitOfflineAndRetryOnlyFailedOnes() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        val g = a.createGroup("Friends", listOf("bilal", "nobody"))
        a.flush(dir.out("ayesha", online = false))
        assertEquals(0, dir.relay.size)
        a.flush(dir.out("ayesha"))
        val id = dbA.chatDao().observeThread(g).first().single().clientId
        // "nobody" has no keys: that copy failed, Bilal's went out.
        assertEquals(listOf("Sending", "Failed"), dbA.chatDao().deliveries(id).map { it.status })
        a.reconnected()
        assertEquals(listOf("Queued", "Failed"), dbA.chatDao().deliveries(id).map { it.status })
        a.flush(dir.out("ayesha"))
        a.onSent(id + "_0")
        assertEquals(MessageStatus.Sent.name, dbA.chatDao().mine(id)!!.status)
        dir.deliver("bilal", b)
        assertEquals(1, lines(dbB, g).size) // the resend did not duplicate
    }

    @Test fun callSignalsAreEncryptedNotStoredAndCallsAreLogged() = runBlocking {
        a.ensureKeys(); b.ensureKeys()
        val id = "0123456789abcdef0123456789abcdef"
        val got = async(kotlinx.coroutines.Dispatchers.Unconfined) { b.callSignals.first() }
        assertTrue(a.sendSignal("bilal", com.lifeos.app.domain.chat.CallSignal(com.lifeos.app.domain.chat.CallSignal.Kind.Offer, id, true, "v=0 secret-sdp"), dir.out("ayesha")))
        assertTrue(dir.relay.none { String(ChatEngine.dec(it.third)).contains("secret-sdp") })
        dir.deliver("bilal", b)
        val (from, signal, _) = got.await()
        assertEquals("ayesha", from)
        assertEquals("v=0 secret-sdp", signal.sdp)
        assertEquals(emptyList<String>(), texts(dbB, "ayesha")) // a signal is not a message
        // Offline: nothing goes out
        assertFalse(a.sendSignal("bilal", com.lifeos.app.domain.chat.CallSignal(com.lifeos.app.domain.chat.CallSignal.Kind.End, id), dir.out("ayesha", online = false)))
        b.logCall("ayesha", id, false, com.lifeos.app.domain.chat.CallFlow.logText(true, false, com.lifeos.app.domain.chat.CallEnd.Missed, 0))
        b.logCall("ayesha", id, false, "again") // one line per call
        val log = dbB.chatDao().observeThread("ayesha").first().single()
        assertEquals("call", log.kind)
        assertEquals(1, dbB.chatDao().observeThreads().first().single().unread)
    }
}
