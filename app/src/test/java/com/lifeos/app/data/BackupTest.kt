package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.core.theme.Profession
import com.lifeos.app.data.backup.Backup
import com.lifeos.app.data.db.ChatKeys
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.emergency.EmergencyStore
import com.lifeos.app.data.prefs.UserPrefs
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.SosContact
import com.lifeos.app.domain.backup.WrongPasswordException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** One phone backs up; a "new phone" (empty database, other file key) restores it. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var oldDb: LifeOsDatabase
    private lateinit var newDb: LifeOsDatabase
    private val prefs by lazy { UserPrefs(app) }
    private val sos by lazy { EmergencyStore(app) }

    @Before fun setUp() {
        oldDb = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        newDb = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() { oldDb.close(); newDb.close() }

    private fun backup(db: LifeOsDatabase, records: RecordFiles, chat: RecordFiles) = Backup({ db }, records, chat, RecordFiles(tmp.newFolder()) { null }, prefs, sos, tmp.newFolder())

    @Test fun everythingComesBackOnANewPhone() = runBlocking {
        val oldRecords = RecordFiles(tmp.newFolder("r1")) { RecordFiles.keyFromPassphrase("old phone") }
        val oldChat = RecordFiles(tmp.newFolder("c1")) { RecordFiles.keyFromPassphrase("old phone") }
        val scan = ByteArray(3000) { (it % 200).toByte() }
        val fileName = oldRecords.save(scan, "image/jpeg")
        val voice = oldChat.save(byteArrayOf(1, 2, 3), "audio/mp4")
        val ammi = oldDb.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
        oldDb.medicineDao().insert(Medicine(memberId = ammi, name = "Metformin", dose = "500 mg", instructions = "after food", times = "08:00,20:00"))
        oldDb.recordDao().insert(MedicalRecord(memberId = ammi, title = "HbA1c", kind = "Report", date = "2026-12-10", fileName = fileName, mimeType = "image/jpeg", addedAtMillis = 0))
        oldDb.chatDao().insertMessage(ChatMessage(clientId = "a", peer = "kamran", fromMe = false, text = "", status = "Received", atMillis = 5, mediaType = "Voice", mediaKey = ByteArray(32) { 7 }, localFile = voice))
        oldDb.chatDao().insertMessage(ChatMessage(clientId = "b", peer = "kamran", fromMe = true, text = "on its way", status = "Queued", atMillis = 6))
        oldDb.chatDao().saveKeys(ChatKeys(identity = byteArrayOf(9), registrationId = 1, signedPreKeyId = 1, signedPreKeyPriv = byteArrayOf(8), signedPreKeyAtMillis = 0, nextOneTimeId = 1))
        prefs.save("Ayesha", Profession.Teacher)
        sos.replaceAll(listOf(SosContact("Bhai", "03001234567")))

        val out = ByteArrayOutputStream()
        backup(oldDb, oldRecords, oldChat).write(out, "Ammi1234".toCharArray())
        val file = out.toByteArray()
        assertTrue(String(file, Charsets.ISO_8859_1).let { "Metformin" !in it && "Ayesha" !in it }) // sealed

        // New phone: profile and SOS gone, other file key.
        prefs.clear(); sos.clear()
        val newRecords = RecordFiles(tmp.newFolder("r2")) { RecordFiles.keyFromPassphrase("new phone") }
        val newChat = RecordFiles(tmp.newFolder("c2")) { RecordFiles.keyFromPassphrase("new phone") }
        val r = backup(newDb, newRecords, newChat).restore(ByteArrayInputStream(file), "Ammi1234".toCharArray())
        assertEquals(2, r.files)

        val member = newDb.familyDao().observeAll().first().single()
        assertEquals("Ammi", member.name)
        assertEquals("Metformin", newDb.medicineDao().allActive().single().name)
        val rec = newDb.recordDao().observeForMember(member.id).first().single()
        assertArrayEquals(scan, newRecords.read(rec.fileName))
        val thread = newDb.chatDao().observeThread("kamran").first()
        assertArrayEquals(ByteArray(32) { 7 }, thread[0].mediaKey)
        assertArrayEquals(byteArrayOf(1, 2, 3), newChat.read(thread[0].localFile!!))
        assertEquals("Failed", thread[1].status) // not sent again by itself
        assertNull(newDb.chatDao().keys()) // chat keys stay with the old phone
        assertEquals("Ayesha", prefs.profile.first().name)
        assertEquals(Profession.Teacher, prefs.profile.first().profession)
        assertEquals("03001234567", sos.contacts.value.single().phone)
    }

    @Test fun wrongPasswordChangesNothing() = runBlocking {
        val records = RecordFiles(tmp.newFolder("r")) { null }
        val chat = RecordFiles(tmp.newFolder("c")) { null }
        oldDb.familyDao().insert(FamilyMember(name = "Abbu", relation = "Father"))
        val out = ByteArrayOutputStream()
        backup(oldDb, records, chat).write(out, "Ammi1234".toCharArray())
        newDb.familyDao().insert(FamilyMember(name = "Me", relation = "Self"))
        assertThrows(WrongPasswordException::class.java) {
            runBlocking { backup(newDb, records, chat).restore(ByteArrayInputStream(out.toByteArray()), "nope-nope".toCharArray()) }
        }
        assertEquals("Me", newDb.familyDao().observeAll().first().single().name)
    }
}
