package com.lifeos.app.data

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.emergency.EmergencyCard
import com.lifeos.app.data.emergency.EmergencyStore
import com.lifeos.app.domain.SosContact
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class EmergencyCardTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: LifeOsDatabase
    private lateinit var store: EmergencyStore
    private lateinit var card: EmergencyCard
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        store = EmergencyStore(app).apply { clear() }
        card = EmergencyCard(app, store) { db }
        EmergencyCard.createChannel(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After fun tearDown() = db.close()

    @Test fun cardShowsOnTheLockScreenOnlyWhenTurnedOn() = runBlocking {
        val me = db.familyDao().insert(FamilyMember(name = "Ayesha", relation = "Self", isSelf = true, bloodGroup = "B+", allergies = "Penicillin"))
        db.medicineDao().insert(Medicine(memberId = me, name = "Metformin", dose = "500 mg", instructions = "", times = "08:00"))
        store.add(SosContact("Bhai", "+923001234567"))

        card.refresh()
        assertTrue(notes.allNotifications.isEmpty())

        store.lockScreenMemberId = me
        card.refresh()
        val n = notes.allNotifications.single()
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Emergency info: Ayesha", n.extras.getString("android.title"))
        val lines = n.extras.getCharSequenceArray("android.textLines")!!.map { it.toString() }
        assertEquals(listOf("Blood group: B+", "Allergies: Penicillin", "Medicines: Metformin 500 mg", "Call Bhai: +923001234567"), lines)

        store.lockScreenMemberId = null
        card.refresh()
        assertTrue(notes.allNotifications.isEmpty())
    }

    @Test fun contactsAreKeptAndLimited() {
        (1..6).forEach { store.add(SosContact("C$it", "0300123456$it")) }
        assertEquals(5, store.contacts.value.size)
        assertFalse(store.add(SosContact("Again", "03001234561")))
        assertEquals(5, EmergencyStore(app).contacts.value.size)
    }
}
