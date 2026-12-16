package com.lifeos.app.data.reminders

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** Says a reminder out loud. An interface so tests can check what would be said. */
fun interface Speaker {
    /** Speaks [text] in the first of [locales] this phone has a voice for. Returns false if none worked. */
    suspend fun say(text: (Locale) -> String, locales: List<Locale>): Boolean
}

/** Uses the phone's own TextToSpeech engine (works offline once the voice is installed). */
class PhoneSpeaker(private val context: Context) : Speaker {
    override suspend fun say(text: (Locale) -> String, locales: List<Locale>): Boolean {
        val ready = CompletableDeferred<Boolean>()
        val tts = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        try {
            if (withTimeoutOrNull(4_000) { ready.await() } != true) return false
            val locale = locales.firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE } ?: return false
            tts.language = locale
            val done = CompletableDeferred<Unit>()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { done.complete(Unit) }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { done.complete(Unit) }
            })
            if (tts.speak(text(locale), TextToSpeech.QUEUE_FLUSH, null, "dose") != TextToSpeech.SUCCESS) return false
            withTimeoutOrNull(8_000) { done.await() }
            return true
        } finally {
            tts.shutdown()
        }
    }
}
