package com.lifeos.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Vital
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.VaccineDose
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * An install from before medical records keeps its family and medicines after the update.
 * Builds a version-1 database from the exported schema (app/schemas/.../1.json), then lets Room
 * open it: Room runs the migration and checks the result matches version 2 exactly.
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-test.db"

    private fun createVersion1() {
        val schema = JSONObject(File("schemas/${LifeOsDatabase::class.java.name}/1.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(name).apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO family_members (id, name, relation, isSelf) VALUES (1, 'Ammi', 'Mother', 0)")
            db.execSQL("INSERT INTO medicines (id, memberId, name, dose, instructions, times, active) VALUES (1, 1, 'Metformin', '500 mg', '', '08:00', 1)")
            db.version = 1
        }
    }

    @Test fun version1OpensAsLatestAndKeepsData() {
        createVersion1()
        val db = Room.databaseBuilder(context, LifeOsDatabase::class.java, name).allowMainThreadQueries().build()
        runBlocking {
            assertEquals("Ammi", db.familyDao().get(1)!!.name)
            assertEquals("Metformin", db.medicineDao().get(1)!!.name)
            // The new table works.
            db.recordDao().insert(MedicalRecord(memberId = 1, title = "CBC", kind = "Report", date = "2026-12-10", fileName = "a.png", mimeType = "image/png", addedAtMillis = 0))
            assertEquals(1, db.recordDao().get(1)!!.memberId)
            db.vitalDao().insert(Vital(memberId = 1, type = "Sugar", value = 132.0, takenAtMillis = 0))
            db.appointmentDao().insert(Appointment(memberId = 1, title = "Dr. Saima", atMillis = 0))
            assertEquals(null, db.familyDao().get(1)!!.birthDate)
            db.vaccineDao().save(VaccineDose(memberId = 1, code = "BCG", givenDate = "2026-10-01"))
            val car = db.assetDao().insert(com.lifeos.app.data.db.Asset(kind = "Car", title = "Corolla", value = 5_200_000, addedAtMillis = 0))
            db.thingFileDao().insert(com.lifeos.app.data.db.ThingFile(ownerType = "asset", ownerId = car, title = "Registration", fileName = "b.jpg", mimeType = "image/jpeg", addedAtMillis = 0))
            assertEquals(1, db.thingFileDao().filesFor("asset", car).size)
            db.billDao().insert(com.lifeos.app.data.db.Bill(kind = "Gas", title = "SNGPL", dueDate = "2026-12-22", addedAtMillis = 0))
            assertEquals(1, db.billDao().unpaid().size)
            db.documentDao().insert(com.lifeos.app.data.db.SavedDocument(kind = "Cnic", title = "CNIC", expiryDate = "2031-08-01", addedAtMillis = 0))
            assertEquals(1, db.documentDao().withExpiry().size)
            db.chatDao().saveContact(com.lifeos.app.data.db.ChatContact("u1", "Bilal", null, 0))
            db.moneyDao().insert(com.lifeos.app.data.db.MoneyEntry(income = false, amount = 1200, category = "Grocery", date = "2026-12-10", addedAtMillis = 0))
        }
        assertEquals(19, db.openHelper.readableDatabase.version)
        db.close()
    }
}
