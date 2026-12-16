package com.lifeos.app.data.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import com.lifeos.app.domain.DocumentEdges
import com.lifeos.app.domain.Quad
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Bitmap work for the scanner: loading, finding the page, flattening it. All on the phone. */
object PageImage {
    /** Photos are kept at most this many pixels on the long side: enough for reading text, light on memory. */
    const val MAX_SIDE = 2200

    /** The page corners in [bitmap] pixels, and whether they were found (false = default frame). */
    fun findPage(bitmap: Bitmap): Pair<Quad, Boolean> {
        val scale = DocumentEdges.WORK_WIDTH.toFloat() / bitmap.width
        val w = DocumentEdges.WORK_WIDTH
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        val grey = IntArray(px.size) { i ->
            val c = px[i]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        val found = DocumentEdges.detect(grey, w, h)
        return if (found != null) found.scale(bitmap.width / w.toFloat(), bitmap.height / h.toFloat()) to true
        else DocumentEdges.defaultQuad(bitmap.width, bitmap.height) to false
    }

    /** Straightens the page inside [quad] into a flat rectangle (a perspective warp). */
    fun flatten(bitmap: Bitmap, quad: Quad): Bitmap {
        val (w, h) = DocumentEdges.outputSize(quad)
        val src = quad.points.flatMap { listOf(it.x, it.y) }.toFloatArray()
        val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        val m = Matrix()
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return bitmap
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return out
    }

    /** Turns a camera frame upright and shrinks it to [MAX_SIDE]. */
    fun upright(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        val scale = minOf(1f, MAX_SIDE.toFloat() / max(bitmap.width, bitmap.height))
        if (rotationDegrees == 0 && scale == 1f) return bitmap
        val m = Matrix().apply { postScale(scale, scale); postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }

    /** Loads a gallery photo upright, already shrunk so a 50 MP photo does not run out of memory. */
    fun load(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
        return upright(bmp, rotation)
    }

    /** Saves the flat page for the reading step; kept in the cache only. */
    fun save(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    fun pageFile(context: Context) = File(context.cacheDir, "scan/page.jpg")
}
