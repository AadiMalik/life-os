package com.lifeos.app.data

import android.graphics.Bitmap
import com.lifeos.app.data.scan.TextReader
import com.lifeos.app.domain.OcrLine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TextReaderTest {
    private val page = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
    private fun line(t: String, top: Float) = OcrLine(t, top, 0f, top + 20f, 200f)

    @Test fun mergesBothReaders() = runBlocking {
        val reader = TextReader(latin = { listOf(line("Total Rs 7,450", 50f)) }, urdu = { listOf(line("بجلی کا بل", 0f)) })
        assertEquals(listOf("بجلی کا بل", "Total Rs 7,450"), reader.read(page).lines.map { it.text })
    }

    @Test fun oneReaderFailingDoesNotLoseTheOther() = runBlocking {
        val reader = TextReader(latin = { error("model missing") }, urdu = { listOf(line("بجلی کا بل", 0f)) })
        assertEquals(listOf("بجلی کا بل"), reader.read(page).lines.map { it.text })
        val latinOnly = TextReader(latin = { listOf(line("Due 18 Dec 2026", 0f)) }, urdu = null)
        assertEquals("Due 18 Dec 2026", latinOnly.read(page).text)
    }
}
