package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.notes.NoteStore
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.TodoLine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoteStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var files: RecordFiles
    private lateinit var store: NoteStore
    private var clock = 1_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        files = RecordFiles(tmp.newFolder("notes")) { RecordFiles.keyFromPassphrase("k") }
        store = NoteStore({ db }, files) { clock++ }
    }

    @After fun tearDown() = db.close()

    @Test fun emptyNewNotesAreNotKept() = runBlocking {
        assertEquals(0L, store.saveText(0, " ", "  \n"))
        assertEquals(0L, store.saveList(0, "", listOf(TodoLine(" "))))
        assertEquals(0, db.noteDao().observeAll().first().size)
    }

    @Test fun textNoteIsCreatedThenChanged() = runBlocking {
        val id = store.saveText(0, "Plumber", "Call Rashid")
        store.saveText(id, "Plumber", "Call Rashid on Saturday")
        val n = db.noteDao().get(id)!!
        assertEquals("Call Rashid on Saturday", n.body)
        assertEquals(1, db.noteDao().observeAll().first().size)
    }

    @Test fun listKeepsItsItemsInOrder() = runBlocking {
        val id = store.saveList(0, "Grocery", listOf(TodoLine("Doodh", true), TodoLine("Aata")))
        store.saveList(id, "Grocery", listOf(TodoLine("Aata"), TodoLine("Chai", false), TodoLine("Doodh", true)))
        val items = db.noteDao().items(id)
        assertEquals(listOf("Aata", "Chai", "Doodh"), items.map { it.text })
        store.setDone(items[1], true)
        assertEquals(listOf(false, true, true), db.noteDao().items(id).map { it.done })
    }

    @Test fun voiceIsSealedAndDeletedWithTheNote() = runBlocking {
        val bytes = ByteArray(300) { it.toByte() }
        val id = store.saveVoice(bytes, 42_000)
        val n = db.noteDao().get(id)!!
        assertArrayEquals(bytes, store.voice(n))
        // Not stored in the clear.
        assertEquals(false, tmp.root.resolve("notes/${n.voiceFile}").readBytes().contentEquals(bytes))
        store.delete(id)
        assertNull(db.noteDao().get(id))
        assertEquals(emptyList<String>(), files.names())
    }

    @Test fun pinnedComeFirst() = runBlocking {
        val a = store.saveText(0, "A", "")
        store.saveText(0, "B", "")
        store.setPinned(a, true)
        assertEquals(listOf("A", "B"), db.noteDao().observeAll().first().map { it.title })
    }
}
