package com.lifeos.app.data.scan

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lifeos.app.domain.OcrLine
import com.lifeos.app.domain.OcrMerge
import com.lifeos.app.domain.ScanText
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Reads lines of text from a page image. Every engine works on the phone, with no internet. */
fun interface TextEngine {
    suspend fun read(page: Bitmap): List<OcrLine>
}

/** Google ML Kit's on-device Latin reader (English letters and numbers); its model ships inside the app. */
class MlKitLatin : TextEngine {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(page: Bitmap): List<OcrLine> = suspendCancellableCoroutine { cont ->
        recognizer.process(InputImage.fromBitmap(page, 0))
            .addOnSuccessListener { result ->
                cont.resume(
                    result.textBlocks.flatMap { it.lines }.mapNotNull { l ->
                        val b = l.boundingBox ?: return@mapNotNull null
                        OcrLine(l.text, b.top.toFloat(), b.left.toFloat(), b.bottom.toFloat(), b.right.toFloat(), l.confidence.takeIf { it > 0f })
                    },
                )
            }
            .addOnFailureListener { cont.resume(emptyList()) }
    }
}

/** Runs the Latin reader and, when present, the Urdu reader, and merges what they saw. */
class TextReader(private val latin: TextEngine = MlKitLatin(), private val urdu: TextEngine? = null) {
    suspend fun read(page: Bitmap): ScanText {
        val en = runCatching { latin.read(page) }.getOrDefault(emptyList())
        val ur = urdu?.let { runCatching { it.read(page) }.getOrDefault(emptyList()) }.orEmpty()
        return OcrMerge.merge(en, ur)
    }
}

/**
 * Tesseract 4 (LSTM) with the Urdu model bundled in `assets/tessdata` (1.4 MB). Tesseract reads
 * from a folder, so the model is copied once into the app's private files.
 */
class TesseractUrdu(private val context: android.content.Context) : TextEngine {
    override suspend fun read(page: Bitmap): List<OcrLine> {
        val root = java.io.File(context.filesDir, "ocr")
        val model = java.io.File(root, "tessdata/urd.traineddata")
        val size = context.assets.openFd("tessdata/urd.traineddata").use { it.length }
        if (model.length() != size) {
            model.parentFile?.mkdirs()
            context.assets.open("tessdata/urd.traineddata").use { input -> model.outputStream().use { input.copyTo(it) } }
        }
        // Tesseract is slow on big pages; 1600 px wide keeps print readable.
        val scale = minOf(1f, 1600f / page.width)
        val img = if (scale < 1f) Bitmap.createScaledBitmap(page, (page.width * scale).toInt(), (page.height * scale).toInt(), true) else page
        val api = com.googlecode.tesseract.android.TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, "urd", com.googlecode.tesseract.android.TessBaseAPI.OEM_LSTM_ONLY)) return emptyList()
            api.pageSegMode = com.googlecode.tesseract.android.TessBaseAPI.PageSegMode.PSM_AUTO
            api.setImage(img)
            api.utF8Text // runs recognition
            val out = mutableListOf<OcrLine>()
            val it = api.resultIterator ?: return emptyList()
            val level = com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
            it.begin()
            do {
                val text = it.getUTF8Text(level)?.trim().orEmpty()
                val r = it.getBoundingRect(level)
                if (text.isNotEmpty()) out += OcrLine(text, r.top / scale, r.left / scale, r.bottom / scale, r.right / scale, it.confidence(level) / 100f)
            } while (it.next(level))
            it.delete()
            // Very unsure lines are usually pictures or stamps read as letters.
            return out.filter { (it.confidence ?: 1f) >= 0.4f }
        } finally {
            api.recycle()
            if (img !== page) img.recycle()
        }
    }
}
