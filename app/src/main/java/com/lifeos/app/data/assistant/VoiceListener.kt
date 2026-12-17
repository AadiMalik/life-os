package com.lifeos.app.data.assistant

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.lifeos.app.domain.VoiceInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Listens inside the app (no Google pop-up, so no "Try again" loop). Tries offline first; if the
 * phone has no offline pack for the language it retries once online; otherwise it stops and says why.
 */
class VoiceListener(private val context: Context) {
    sealed interface State {
        data object Idle : State
        data class Listening(val heard: String = "") : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var recognizer: SpeechRecognizer? = null

    val available: Boolean get() = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun start(tag: String, onText: (String) -> Unit, onStop: (VoiceInput.Why) -> Unit) {
        stop()
        listen(tag, offline = true, onText, onStop)
    }

    private fun listen(tag: String, offline: Boolean, onText: (String) -> Unit, onStop: (VoiceInput.Why) -> Unit) {
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        _state.value = State.Listening()
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partial: Bundle?) {
                val t = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) _state.value = State.Listening(t)
            }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                finish()
                if (t.isBlank()) onStop(VoiceInput.Why.NotHeard) else onText(t)
            }
            override fun onError(error: Int) {
                finish()
                when (val next = VoiceInput.afterError(error, offline)) {
                    VoiceInput.Next.RetryOnline -> listen(tag, offline = false, onText, onStop)
                    is VoiceInput.Next.Stop -> onStop(next.why)
                }
            }
        })
        val i = VoiceInput.intent(tag, "", preferOffline = offline)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        if (Build.VERSION.SDK_INT >= 34) {
            // Lets Urdu and English both be understood whichever was chosen.
            i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES, arrayListOf(tag, if (tag.startsWith("ur")) "en-US" else "ur-PK"))
        }
        runCatching { r.startListening(i) }.onFailure { finish(); onStop(VoiceInput.Why.Other) }
    }

    private fun finish() {
        recognizer?.destroy()
        recognizer = null
        _state.value = State.Idle
    }

    fun stop() {
        recognizer?.cancel()
        finish()
    }
}
