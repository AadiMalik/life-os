package com.lifeos.app.domain

/** One line of text read from a page, with its position (page pixels) and the engine's confidence 0..1 if known. */
data class OcrLine(val text: String, val top: Float, val left: Float, val bottom: Float, val right: Float, val confidence: Float? = null) {
    val height get() = bottom - top
}

/** Everything read from one page, top to bottom. */
data class ScanText(val lines: List<OcrLine>) {
    val text: String get() = lines.joinToString("\n") { it.text }
    val hasUrdu: Boolean get() = lines.any { Scripts.isUrdu(it.text) }
    val isEmpty: Boolean get() = lines.isEmpty()
}

object Scripts {
    private fun arabic(c: Char) = c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'
    private fun latin(c: Char) = c in 'A'..'Z' || c in 'a'..'z'

    /** Share of letters in Arabic script (Urdu), 0..1. */
    fun urduShare(text: String): Float {
        var a = 0; var l = 0
        text.forEach { if (arabic(it)) a++ else if (latin(it) || it.isLetter()) l++ }
        return if (a + l == 0) 0f else a.toFloat() / (a + l)
    }

    fun isUrdu(text: String) = urduShare(text) >= 0.5f
}

/**
 * Joins what two readers saw on the same page: the Latin reader (English, numbers) and the Urdu
 * reader. Each line is taken from the reader that is good at its script; where both read the same
 * spot, the Latin reader wins for Latin/number lines and the Urdu reader for Urdu lines.
 */
object OcrMerge {
    fun merge(latin: List<OcrLine>, urdu: List<OcrLine>): ScanText {
        val urduLines = urdu.filter { Scripts.isUrdu(it.text) && it.text.isNotBlank() }
        val kept = latin.filter { l -> l.text.isNotBlank() && urduLines.none { u -> overlap(l, u) > 0.5f && !looksLatin(l.text) } }
        return ScanText(sortLines(kept + urduLines))
    }

    /** Reading order: by line (rows whose middles are close), then left to right for English. */
    fun sortLines(lines: List<OcrLine>): List<OcrLine> {
        val sorted = lines.sortedBy { (it.top + it.bottom) / 2 }
        val rows = mutableListOf<MutableList<OcrLine>>()
        sorted.forEach { line ->
            val mid = (line.top + line.bottom) / 2
            val row = rows.lastOrNull()
            val rowMid = row?.let { r -> r.map { (it.top + it.bottom) / 2 }.average().toFloat() }
            val tol = row?.let { r -> r.maxOf { it.height } * 0.5f } ?: 0f
            if (row != null && rowMid != null && kotlin.math.abs(mid - rowMid) <= tol) row += line else rows += mutableListOf(line)
        }
        // Urdu reads right to left, so an Urdu row starts from its right-most piece.
        return rows.flatMap { r -> if (r.count { Scripts.isUrdu(it.text) } * 2 > r.size) r.sortedByDescending { it.right } else r.sortedBy { it.left } }
    }

    /** Part of the smaller box covered by the other one. */
    fun overlap(a: OcrLine, b: OcrLine): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0 || h <= 0) return 0f
        val small = minOf((a.right - a.left) * a.height, (b.right - b.left) * b.height)
        return if (small <= 0) 0f else (w * h) / small
    }

    /** A Latin-reader line that is real English or numbers rather than noise from Urdu letters. */
    fun looksLatin(text: String): Boolean {
        val t = text.filter { !it.isWhitespace() }
        if (t.isEmpty()) return false
        val good = t.count { it.isLetterOrDigit() || it in ".,:/-()%" }
        val digits = t.count { it.isDigit() }
        val words = text.split(Regex("\\s+")).count { w -> w.length >= 3 && w.all { it.isLetter() } && w.any { c -> c in "aeiouAEIOU" } }
        return good.toFloat() / t.length > 0.85f && (digits >= 3 || words >= 1)
    }
}
