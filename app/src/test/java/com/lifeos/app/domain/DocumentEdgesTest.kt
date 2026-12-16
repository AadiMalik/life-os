package com.lifeos.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class DocumentEdgesTest {
    private val w = 240
    private val h = 320

    /** A light page (polygon) on a darker, slightly noisy table. */
    private fun photo(page: Quad?, bg: Int = 70, paper: Int = 215, noise: Int = 18): IntArray {
        val rnd = Random(7)
        return IntArray(w * h) { i ->
            val x = i % w + 0.5f; val y = i / w + 0.5f
            val base = if (page != null && inside(page, x, y)) paper else bg
            (base + rnd.nextInt(-noise, noise + 1)).coerceIn(0, 255)
        }
    }

    private fun inside(q: Quad, x: Float, y: Float): Boolean {
        val p = q.points
        var sign = 0
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]
            val c = (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)
            val s = if (c >= 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    private fun assertNear(expected: Pt, actual: Pt, tol: Float = 6f) {
        assertTrue("expected $expected got $actual", DocumentEdges.dist(expected, actual) <= tol)
    }

    @Test fun findsAStraightPage() {
        val page = Quad(Pt(40f, 50f), Pt(200f, 50f), Pt(200f, 280f), Pt(40f, 280f))
        val q = DocumentEdges.detect(photo(page), w, h)
        assertNotNull(q)
        page.points.zip(q!!.points).forEach { (e, a) -> assertNear(e, a) }
    }

    @Test fun findsATiltedPage() {
        val c = Pt(120f, 160f)
        val a = Math.toRadians(12.0)
        fun rot(x: Float, y: Float) = Pt(
            (c.x + (x - c.x) * cos(a) - (y - c.y) * sin(a)).toFloat(),
            (c.y + (x - c.x) * sin(a) + (y - c.y) * cos(a)).toFloat(),
        )
        val page = Quad(rot(60f, 60f), rot(180f, 60f), rot(180f, 260f), rot(60f, 260f))
        val q = DocumentEdges.detect(photo(page), w, h)!!
        page.points.zip(q.points).forEach { (e, a2) -> assertNear(e, a2, 8f) }
    }

    @Test fun findsAPerspectivePage() {
        // Photographed at an angle: the top edge is shorter than the bottom.
        val page = Quad(Pt(70f, 40f), Pt(170f, 40f), Pt(220f, 300f), Pt(20f, 300f))
        val q = DocumentEdges.detect(photo(page), w, h)!!
        page.points.zip(q.points).forEach { (e, a) -> assertNear(e, a) }
    }

    @Test fun nothingOnAPlainTable() {
        assertNull(DocumentEdges.detect(photo(null), w, h))
    }

    @Test fun tooSmallOrLowContrastIsIgnored() {
        val tiny = Quad(Pt(100f, 100f), Pt(130f, 100f), Pt(130f, 140f), Pt(100f, 140f))
        assertNull(DocumentEdges.detect(photo(tiny), w, h))
        val page = Quad(Pt(40f, 50f), Pt(200f, 50f), Pt(200f, 280f), Pt(40f, 280f))
        assertNull(DocumentEdges.detect(photo(page, bg = 120, paper = 135, noise = 2), w, h))
    }

    @Test fun outputSizeUsesTheLongerEdges() {
        val q = Quad(Pt(70f, 40f), Pt(170f, 40f), Pt(220f, 300f), Pt(20f, 300f))
        val (ow, oh) = DocumentEdges.outputSize(q)
        assertEquals(200, ow)
        assertTrue(oh in 264..266)
    }

    @Test fun defaultFrameAndDragging() {
        val d = DocumentEdges.defaultQuad(100, 200)
        assertEquals(Pt(8f, 16f), d.tl)
        assertEquals(Pt(92f, 184f), d.br)
        assertEquals(2, DocumentEdges.nearestCorner(d, Pt(90f, 180f), 20f))
        assertNull(DocumentEdges.nearestCorner(d, Pt(50f, 100f), 20f))
        assertEquals(Pt(0f, 200f), DocumentEdges.clamp(Pt(-5f, 260f), 100f, 200f))
        assertEquals(Pt(1f, 1f), d.with(0, Pt(1f, 1f)).tl)
    }

    @Test fun convexity() {
        assertTrue(DocumentEdges.isConvex(DocumentEdges.defaultQuad(100, 100)))
        // Corners crossed (bow-tie) after a bad drag.
        assertFalse(DocumentEdges.isConvex(Quad(Pt(0f, 0f), Pt(100f, 100f), Pt(100f, 0f), Pt(0f, 100f))))
    }
}
