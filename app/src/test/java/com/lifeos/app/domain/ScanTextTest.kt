package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTextTest {
    private fun line(t: String, top: Float, left: Float = 10f, right: Float = 300f, h: Float = 30f) = OcrLine(t, top, left, top + h, right)

    @Test fun scripts() {
        assertTrue(Scripts.isUrdu("بجلی کا بل"))
        assertFalse(Scripts.isUrdu("Electricity bill"))
        assertTrue(Scripts.isUrdu("رقم Rs 7,450 واجب الادا"))
        assertFalse(Scripts.isUrdu("12/12/2026"))
    }

    @Test fun latinLinesAreTrustedOnlyWhenTheyLookReal() {
        assertTrue(OcrMerge.looksLatin("Amount due Rs 7,450"))
        assertTrue(OcrMerge.looksLatin("07 11234 5678900"))
        assertFalse(OcrMerge.looksLatin("~;' ,\\ Jl"))
    }

    @Test fun mergeKeepsEachScriptFromItsReaderInReadingOrder() {
        val latin = listOf(
            line("LESCO Electricity bill", 10f),
            line("~;' ,\\ Jl", 60f), // ML Kit's noise over an Urdu line
            line("Amount due Rs 7,450", 110f),
        )
        val urdu = listOf(
            line("بجلی کا بل", 58f),
            line("Arnount", 110f), // Tesseract-Urdu misreading English is dropped
        )
        val merged = OcrMerge.merge(latin, urdu)
        assertEquals(listOf("LESCO Electricity bill", "بجلی کا بل", "Amount due Rs 7,450"), merged.lines.map { it.text })
        assertTrue(merged.hasUrdu)
        assertEquals("LESCO Electricity bill\nبجلی کا بل\nAmount due Rs 7,450", merged.text)
    }

    @Test fun rowsReadLeftToRightOrRightToLeft() {
        val en = listOf(line("Due", 100f, 200f, 260f), line("Total", 102f, 10f, 80f))
        assertEquals(listOf("Total", "Due"), OcrMerge.sortLines(en).map { it.text })
        val ur = listOf(line("کل", 100f, 10f, 80f), line("رقم", 101f, 200f, 260f))
        assertEquals(listOf("رقم", "کل"), OcrMerge.sortLines(ur).map { it.text })
    }

    @Test fun overlapIsShareOfTheSmallerBox() {
        val a = line("a", 0f, 0f, 100f, 20f)
        val b = line("b", 10f, 50f, 70f, 20f)
        assertEquals(0.5f, OcrMerge.overlap(a, b), 0.001f)
        assertEquals(0f, OcrMerge.overlap(a, line("c", 100f)), 0.001f)
    }
}
