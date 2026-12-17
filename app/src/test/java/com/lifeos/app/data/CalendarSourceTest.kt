package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.Appointment
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.SavedDocument
import com.lifeos.app.data.db.VaccineDose
import com.lifeos.app.domain.CalKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class CalendarSourceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase

    @Before fun setUp() { db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build() }
    @After fun tearDown() = db.close()

    @Test fun everythingWithADateInTheMonth() = runBlocking {
        val ammi = db.familyDao().insert(FamilyMember(name = "Ammi", relation = "Mother", birthDate = "1965-12-03"))
        val ali = db.familyDao().insert(FamilyMember(name = "Ali", relation = "Son", birthDate = "2026-11-05"))
        db.vaccineDao().save(VaccineDose(memberId = ali, code = "OPV-1", givenDate = "2026-12-17"))
        val at = { d: Int, h: Int -> LocalDateTime.of(2026, 12, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli() }
        db.appointmentDao().insert(Appointment(memberId = ammi, title = "Dr. Saima", atMillis = at(20, 17)))
        db.appointmentDao().insert(Appointment(memberId = ammi, title = "Next year", atMillis = LocalDateTime.of(2027, 1, 2, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()))
        db.billDao().insert(Bill(kind = "Electricity", title = "LESCO", dueDate = "2026-12-15", paidDate = "2026-12-10", addedAtMillis = 0))
        db.billDao().insert(Bill(kind = "Gas", title = "SNGPL", dueDate = "2026-11-30", addedAtMillis = 0))
        db.documentDao().insert(SavedDocument(kind = "Cnic", title = "CNIC", holder = "Ammi", expiryDate = "2026-12-28", addedAtMillis = 0))

        val items = CalendarSource(db, ZoneOffset.UTC).month(YearMonth.of(2026, 12)).first()
        val seen = items.sortedBy { it.date }.map { "${it.date.dayOfMonth} ${it.kind} ${it.title}${if (it.done) " (done)" else ""}" }
        assertEquals(
            listOf(
                "3 Birthday Ammi", "15 Bill LESCO (done)", "17 Vaccine Penta-1, PCV-1, Rota-1", "20 Appointment Dr. Saima", "28 Document CNIC",
            ),
            seen,
        )
        // A baby's first birthday is next year, not the day it was born.
        assertEquals(0, items.count { it.kind == CalKind.Birthday && it.title == "Ali" })
    }
}
