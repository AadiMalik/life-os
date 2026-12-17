package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.chat.ChatDirectory
import com.lifeos.app.data.chat.ChatPeople
import com.lifeos.app.data.chat.ChatUser
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.chat.ChatText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChatDirectoryTest {
    private lateinit var db: LifeOsDatabase
    private val asked = mutableListOf<List<String>>()
    private val server = mapOf("sara@mail.pk" to ChatUser("u-sara", "Sara"), "kamran@clinic.pk" to ChatUser("u-kamran", "Dr. Kamran"))
    private val people = object : ChatPeople {
        override suspend fun matchEmails(hashes: List<String>): List<Pair<String, ChatUser>> {
            asked += hashes
            return server.filterKeys { ChatText.emailHash(it) in hashes }.map { (e, u) -> ChatText.emailHash(e) to u }
        }
        override suspend fun user(uid: String) = server.values.firstOrNull { it.uid == uid }
    }

    @Before fun setUp() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Application>(), LifeOsDatabase::class.java).allowMainThreadQueries().build() }
    @After fun tearDown() = db.close()

    @Test fun findsOnlyHashesAndSavesContacts() = runBlocking {
        val dir = ChatDirectory(db, people) { 7 }
        val found = dir.find(listOf(" Sara@Mail.pk", "sara@mail.pk", "nobody@x.pk", "not an email", "kamran@clinic.pk"))
        assertEquals(listOf("Dr. Kamran", "Sara"), found.map { it.name })
        assertEquals("sara@mail.pk", found.last().email)
        // Three distinct valid emails, sent as hashes only.
        assertEquals(3, asked.single().size)
        assertTrue(asked.single().none { "@" in it })
        assertEquals(setOf("u-sara", "u-kamran"), db.chatDao().observeContacts().first().map { it.uid }.toSet())
    }

    @Test fun keepsCircleWhenFoundAgain() = runBlocking {
        db.chatDao().saveContact(ChatContact("u-sara", "Sara old", null, 1, "Family"))
        ChatDirectory(db, people).find(listOf("sara@mail.pk"))
        val c = db.chatDao().contact("u-sara")!!
        assertEquals("Sara", c.name)
        assertEquals("Family", c.circle)
        assertEquals("sara@mail.pk", c.email)
    }

    @Test fun namesPeopleWhoWroteFirst() = runBlocking {
        db.chatDao().saveContact(ChatContact("u-kamran", "u-kamran", null, 1))
        db.chatDao().saveContact(ChatContact("u-gone", "u-gone", null, 1))
        db.chatDao().insertMessage(ChatMessage(clientId = "1", peer = "u-kamran", fromMe = false, text = "hi", status = "Received", atMillis = 5))
        ChatDirectory(db, people).refreshNames()
        assertEquals("Dr. Kamran", db.chatDao().contact("u-kamran")!!.name)
        assertEquals("u-gone", db.chatDao().contact("u-gone")!!.name)
        val row = db.chatDao().observeThreads().first().single()
        assertEquals("Dr. Kamran", row.name)
    }
}
