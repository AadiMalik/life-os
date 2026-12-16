package com.lifeos.app.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** A point in image pixels (or in 0..1 when normalised). */
data class Pt(val x: Float, val y: Float)

/** The four page corners, always in the order top-left, top-right, bottom-right, bottom-left. */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {
    val points get() = listOf(tl, tr, br, bl)

    fun scale(sx: Float, sy: Float) = Quad(tl.s(sx, sy), tr.s(sx, sy), br.s(sx, sy), bl.s(sx, sy))

    /** Replaces corner [i] (0 = top-left, clockwise). */
    fun with(i: Int, p: Pt) = when (i) { 0 -> copy(tl = p); 1 -> copy(tr = p); 2 -> copy(br = p); else -> copy(bl = p) }

    private fun Pt.s(sx: Float, sy: Float) = Pt(x * sx, y * sy)
}

/**
 * Finds a paper page in a photo, fully offline and without any library.
 *
 * The photo is shrunk to a small grey image first (about 300 px wide). A page is usually lighter
 * than the table under it, so: blur, split light from dark with Otsu's threshold, keep the
 * largest light region that does not cover the whole frame, and take its four extreme corners.
 * When nothing page-like is found the caller shows a default frame the user can drag.
 */
object DocumentEdges {
    const val WORK_WIDTH = 320
    /** A page must fill at least this part of the photo to be believed. */
    const val MIN_AREA = 0.12f
    /** Default frame when no page is found: inset from each side by this fraction. */
    const val DEFAULT_INSET = 0.08f

    /** [grey] is width*height luminance values 0..255, row by row. Returns corners in the same pixels, or null. */
    fun detect(grey: IntArray, width: Int, height: Int): Quad? {
        require(grey.size == width * height)
        if (width < 16 || height < 16) return null
        val blurred = boxBlur(grey, width, height, 2)
        val t = otsu(blurred)
        val light = BooleanArray(blurred.size) { blurred[it] > t }
        // Not enough contrast between page and background.
        val (lo, hi) = means(blurred, light)
        if (hi - lo < 25) return null

        val region = largestRegion(light, width, height) ?: return null
        val area = region.size.toFloat() / (width * height)
        if (area < MIN_AREA || area > 0.97f) return null

        val quad = corners(region, width)
        val quadArea = area(quad) / (width * height)
        if (quadArea < MIN_AREA) return null
        // A real page fills most of its own corner shape; a blob (a hand, a lamp) does not.
        if (region.size / (quadArea * width * height) < 0.75f) return null
        if (!isConvex(quad)) return null
        return quad
    }

    fun defaultQuad(width: Int, height: Int): Quad {
        val dx = width * DEFAULT_INSET
        val dy = height * DEFAULT_INSET
        return Quad(Pt(dx, dy), Pt(width - dx, dy), Pt(width - dx, height - dy), Pt(dx, height - dy))
    }

    /** The flat page size the corners become: the longer of each pair of opposite edges. */
    fun outputSize(q: Quad): Pair<Int, Int> {
        val w = max(dist(q.tl, q.tr), dist(q.bl, q.br))
        val h = max(dist(q.tl, q.bl), dist(q.tr, q.br))
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /** Keeps a dragged corner inside the image. */
    fun clamp(p: Pt, width: Float, height: Float) = Pt(p.x.coerceIn(0f, width), p.y.coerceIn(0f, height))

    /** Index of the corner nearest [p] within [reach], or null. */
    fun nearestCorner(q: Quad, p: Pt, reach: Float): Int? =
        q.points.withIndex().minByOrNull { dist(it.value, p) }?.takeIf { dist(it.value, p) <= reach }?.index

    fun area(q: Quad): Float {
        val p = q.points
        var s = 0f
        for (i in p.indices) { val a = p[i]; val b = p[(i + 1) % p.size]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2f
    }

    fun isConvex(q: Quad): Boolean {
        val p = q.points
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross == 0f) return false
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    internal fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

    internal fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val tmp = IntArray(src.size)
        val out = IntArray(src.size)
        for (y in 0 until h) {
            var sum = 0; var n = 0
            for (x in -r..r) if (x in 0 until w) { sum += src[y * w + x]; n++ }
            for (x in 0 until w) {
                tmp[y * w + x] = sum / n
                val drop = x - r; val add = x + r + 1
                if (drop >= 0) { sum -= src[y * w + drop]; n-- }
                if (add < w) { sum += src[y * w + add]; n++ }
            }
        }
        for (x in 0 until w) {
            var sum = 0; var n = 0
            for (y in -r..r) if (y in 0 until h) { sum += tmp[y * w + x]; n++ }
            for (y in 0 until h) {
                out[y * w + x] = sum / n
                val drop = y - r; val add = y + r + 1
                if (drop >= 0) { sum -= tmp[drop * w + x]; n-- }
                if (add < h) { sum += tmp[add * w + x]; n++ }
            }
        }
        return out
    }

    /** Otsu's method: the grey level that best separates two groups. */
    internal fun otsu(v: IntArray): Int {
        val hist = IntArray(256)
        v.forEach { hist[it.coerceIn(0, 255)]++ }
        val total = v.size.toDouble()
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0.0; var best = 0.0; var t = 127
        for (i in 0..255) {
            wB += hist[i]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        return t
    }

    private fun means(v: IntArray, light: BooleanArray): Pair<Int, Int> {
        var sl = 0L; var nl = 0; var sh = 0L; var nh = 0
        for (i in v.indices) if (light[i]) { sh += v[i]; nh++ } else { sl += v[i]; nl++ }
        return (if (nl == 0) 0 else (sl / nl).toInt()) to (if (nh == 0) 0 else (sh / nh).toInt())
    }

    /** Pixel indexes of the largest 4-connected light region. */
    internal fun largestRegion(light: BooleanArray, w: Int, h: Int): IntArray? {
        val seen = BooleanArray(light.size)
        val stack = IntArray(light.size)
        var best: IntArray? = null
        val buf = IntArray(light.size)
        for (start in light.indices) {
            if (!light[start] || seen[start]) continue
            var top = 0; var count = 0
            stack[top++] = start; seen[start] = true
            while (top > 0) {
                val i = stack[--top]
                buf[count++] = i
                val x = i % w; val y = i / w
                if (x > 0) { val j = i - 1; if (light[j] && !seen[j]) { seen[j] = true; stack[top++] = j } }
                if (x < w - 1) { val j = i + 1; if (light[j] && !seen[j]) { seen[j] = true; stack[top++] = j } }
                if (y > 0) { val j = i - w; if (light[j] && !seen[j]) { seen[j] = true; stack[top++] = j } }
                if (y < h - 1) { val j = i + w; if (light[j] && !seen[j]) { seen[j] = true; stack[top++] = j } }
            }
            if (count > (best?.size ?: 0)) best = buf.copyOf(count)
        }
        return best
    }

    /** Extreme points: top-left has the smallest x+y, bottom-right the largest, and so on. */
    internal fun corners(region: IntArray, w: Int): Quad {
        var tl = 0; var tr = 0; var br = 0; var bl = 0
        var minS = Int.MAX_VALUE; var maxS = Int.MIN_VALUE; var maxD = Int.MIN_VALUE; var minD = Int.MAX_VALUE
        for (i in region) {
            val x = i % w; val y = i / w
            val s = x + y; val d = x - y
            if (s < minS) { minS = s; tl = i }
            if (s > maxS) { maxS = s; br = i }
            if (d > maxD) { maxD = d; tr = i }
            if (d < minD) { minD = d; bl = i }
        }
        fun pt(i: Int) = Pt((i % w).toFloat(), (i / w).toFloat())
        return Quad(pt(tl), pt(tr), pt(br), pt(bl))
    }
}
