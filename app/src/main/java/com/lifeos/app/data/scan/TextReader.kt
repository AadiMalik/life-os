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
