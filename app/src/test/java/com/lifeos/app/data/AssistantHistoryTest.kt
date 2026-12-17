package com.lifeos.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lifeos.app.data.db.AssistantTurn
import com.lifeos.app.data.db.LifeOsDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssistantHistoryTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(app, LifeOsDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.assistantDao()

    @After fun tearDown() = db.close()

    @Test fun historyIsKeptInOrderTrimmedAndCleared() = runBlocking {
        repeat(5) { i -> dao.insert(AssistantTurn(atMillis = i.toLong(), question = "q$i", answer = "a$i", actionLabel = if (i == 4) "Open" else "", actionRoute = if (i == 4) "health" else "")) }
        assertEquals(listOf("q0", "q1", "q2", "q3", "q4"), dao.observe().first().map { it.question })
        dao.trim(3)
        val kept = dao.observe().first()
        assertEquals(listOf("q2", "q3", "q4"), kept.map { it.question })
        assertEquals("health", kept.last().actionRoute)
        dao.clear()
        assertEquals(0, dao.observe().first().size)
    }
}
