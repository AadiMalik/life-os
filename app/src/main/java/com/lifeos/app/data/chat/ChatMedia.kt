package com.lifeos.app.data.chat

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.lifeos.app.data.scan.PageImage
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.MediaType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max

class MediaTooLargeException : IOException("file too large")

/** A file ready to send: photos are already shrunk. */
class PreparedMedia(val type: MediaType, val bytes: ByteArray, val mime: String, val name: String, val durationMs: Long = 0)

/** Android side of chat files: reading what the user picked, opening and playing received ones. */
object ChatMedia {
    /** Photos are sent at most this many pixels on the long side, as JPEG: sharp on a phone, light on data. */
    const val PHOTO_SIDE = 1600

    fun prepare(context: Context, uri: Uri): PreparedMedia {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0); if (!c.isNull(1)) size = c.getLong(1) }
        }
        val type = ChatText.typeFor(mime).let { if (it == MediaType.Voice) MediaType.File else it }
        if (type == MediaType.Photo) {
            val bmp = PageImage.load(context, uri) ?: throw IOException("not a photo")
            val scale = minOf(1f, PHOTO_SIDE.toFloat() / max(bmp.width, bmp.height))
            val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 82, out)
            return PreparedMedia(MediaType.Photo, out.toByteArray(), "image/jpeg", ChatText.safeName(name, "photo.jpg").substringBeforeLast('.') + ".jpg")
        }
        if (size > ChatEngine.MAX_MEDIA_BYTES) throw MediaTooLargeException()
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                buf.write(chunk, 0, n)
                if (buf.size() > ChatEngine.MAX_MEDIA_BYTES) throw MediaTooLargeException()
            }
            buf.toByteArray()
        } ?: throw IOException("cannot read")
        val duration = if (type == MediaType.Video) runCatching {
            MediaMetadataRetriever().run {
                try { setDataSource(context, uri); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0 } finally { release() }
            }
        }.getOrDefault(0) else 0
        return PreparedMedia(type, bytes, mime, ChatText.safeName(name, if (type == MediaType.Video) "video.mp4" else "file"), duration)
    }

    /** A small picture for a photo bubble. */
    fun thumbnail(bytes: ByteArray, side: Int = 720): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /**
     * Puts an opened copy in the cache (cleared each time) and returns an intent to view it in
     * another app. The copy is needed because other apps cannot read the sealed file.
     */
    fun viewIntent(context: Context, bytes: ByteArray, name: String, mime: String): Intent {
        val dir = File(context.cacheDir, "chat-open").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, ChatText.safeName(name, "file")).apply { writeBytes(bytes) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(view, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** An opened voice note for the player; only one at a time lives in the cache. */
    fun playable(context: Context, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "chat-play").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        return File(dir, "voice-${System.nanoTime()}.m4a").apply { writeBytes(bytes) }
    }
}

/** Records one voice note (AAC in MP4) into the cache. */
class VoiceRecorder(private val context: Context, private val maxMs: Long = MAX_MS) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start() {
        cancel()
        val f = File(context.cacheDir, "chat-rec").apply { mkdirs() }.let { File(it, "note.m4a") }
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(32_000)
        r.setAudioSamplingRate(22_050)
        r.setMaxDuration(maxMs.toInt())
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        recorder = r; file = f; startedAt = System.currentTimeMillis()
    }

    /** Stops and returns the note, or null when it was too short to keep. */
    fun stop(): PreparedMedia? {
        val r = recorder ?: return null
        val ms = System.currentTimeMillis() - startedAt
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file ?: return null
        file = null
        if (!ok || ms < 800) { f.delete(); return null }
        val bytes = f.readBytes().also { f.delete() }
        return PreparedMedia(MediaType.Voice, bytes, "audio/mp4", "", ms.coerceAtMost(maxMs))
    }

    fun cancel() {
        recorder?.let { runCatching { it.stop() }; it.release() }
        recorder = null
        file?.delete(); file = null
    }

    companion object { const val MAX_MS = 5 * 60_000L }
}
