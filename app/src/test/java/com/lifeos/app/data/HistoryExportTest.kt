package com.lifeos.app.data

import android.app.Application
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.Vital
import com.lifeos.app.data.report.HistoryExport
import com.lifeos.app.domain.VitalType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class HistoryExportTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var export: HistoryExport
    private val now = LocalDateTime.of(2026, 12, 16, 9, 0)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        export = HistoryExport(app, db) { header, sections, file ->
            file.writeText(header + "\n" + sections.joinToString("\n") { s -> s.title + ": " + s.rows.joinToString { "${it.first}=${it.second}" } })
        }
    }

    @After fun tearDown() = db.close()

    @Test fun readsTheMemberFromTheDatabase() = runBlocking {
        val id = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother", bloodGroup = "B+"))
        db.medicineDao().insert(Medicine(memberId = id, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00"))
        db.medicineDao().insert(Medicine(memberId = id, name = "Old", dose = "", instructions = "", times = "08:00", active = false))
        val ms = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        db.vitalDao().insert(Vital(memberId = id, type = VitalType.Sugar.name, value = 110.0, timing = "Fasting", takenAtMillis = ms))
        val input = export.input(id)!!
        assertEquals("B+", input.bloodGroup)
        assertEquals(listOf(listOf("Metformin", "500 mg", "08:00", "")), input.medicines)
        assertEquals(listOf("Old"), input.stoppedMedicines)
        assertEquals("fasting", input.vitals.single().third)
        assertEquals(now, input.vitals.single().second.at)
    }

    @Test fun missingMemberGivesNothing() = runBlocking {
        assertNull(export.write(42, now))
    }

    @Test fun writesAPdfAndSharesIt() = runBlocking {
        val id = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother"))
        val file = export.write(id, now)!!
        assertTrue(file.readText().startsWith("Medical history: Ammi"))
        assertTrue(file.readText().contains("Blood group=Not recorded"))
        // A second export replaces the first rather than piling up shared histories.
        export.write(id, now.plusDays(1))
        assertEquals(1, file.parentFile!!.listFiles()!!.size)
        assertEquals("Medical history - Ammi - 2026-12-16.pdf", file.name)
        val chooser = export.shareIntent(file)
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/pdf", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
