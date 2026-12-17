package com.lifeos.app.domain

import android.content.Intent
import android.speech.RecognizerIntent
import java.util.Locale

/** Which language the user speaks to the assistant (Settings → Assistant). */
enum class VoiceLanguage { Phone, English, Urdu;
    companion object { fun fromKey(k: String?) = entries.firstOrNull { it.name == k } ?: Phone }
}

/** Speech to text through the phone's own recognizer, offline when the phone has the language. */
object VoiceInput {
    /** Urdu when the app is in Urdu (the parser reads Urdu script too); otherwise the phone's language. */
    fun languageTag(language: AppLanguage, phone: Locale = Locale.getDefault()): String =
        if (language == AppLanguage.Urdu || (language == AppLanguage.System && phone.language == "ur")) "ur-PK" else phone.toLanguageTag()

    /** The voice setting wins; "Phone" falls back to the app language rule above. */
    fun languageTag(voice: VoiceLanguage, app: AppLanguage, phone: Locale = Locale.getDefault()): String = when (voice) {
        VoiceLanguage.English -> if (phone.language == "en") phone.toLanguageTag() else "en-US"
        VoiceLanguage.Urdu -> "ur-PK"
        VoiceLanguage.Phone -> languageTag(app, phone)
    }

    /** For the phone's own listening screen (used only where our in-app listener is not available). */
    fun intent(tag: String, prompt: String, preferOffline: Boolean = false): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)

    fun intent(language: AppLanguage, stringResource: String): Intent = intent(languageTag(language), stringResource)

    /**
     * What to do after the recognizer fails. The old way (the phone's dialog, forced offline) kept
     * saying "Try again" when the phone had no offline pack for the language: now the first try is
     * offline, a missing language or offline failure retries once online, and anything else stops
     * with a message instead of looping.
     */
    sealed interface Next {
        data object RetryOnline : Next
        data class Stop(val why: Why) : Next
    }
    enum class Why { NotHeard, NoLanguage, NoInternet, Busy, NoPermission, Other }

    // android.speech.SpeechRecognizer error codes (kept here so the rule is testable on the JVM).
    const val ERROR_NETWORK_TIMEOUT = 1
    const val ERROR_NETWORK = 2
    const val ERROR_AUDIO = 3
    const val ERROR_SERVER = 4
    const val ERROR_CLIENT = 5
    const val ERROR_SPEECH_TIMEOUT = 6
    const val ERROR_NO_MATCH = 7
    const val ERROR_RECOGNIZER_BUSY = 8
    const val ERROR_INSUFFICIENT_PERMISSIONS = 9
    const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    const val ERROR_LANGUAGE_UNAVAILABLE = 13
    const val ERROR_SERVER_DISCONNECTED = 11

    fun afterError(code: Int, wasOffline: Boolean): Next = when (code) {
        ERROR_LANGUAGE_UNAVAILABLE, ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_SERVER, ERROR_SERVER_DISCONNECTED, ERROR_CLIENT ->
            if (wasOffline) Next.RetryOnline else Next.Stop(if (code == ERROR_LANGUAGE_NOT_SUPPORTED || code == ERROR_LANGUAGE_UNAVAILABLE) Why.NoLanguage else Why.Other)
        ERROR_NETWORK, ERROR_NETWORK_TIMEOUT -> Next.Stop(Why.NoInternet)
        ERROR_NO_MATCH, ERROR_SPEECH_TIMEOUT -> Next.Stop(Why.NotHeard)
        ERROR_RECOGNIZER_BUSY -> Next.Stop(Why.Busy)
        ERROR_INSUFFICIENT_PERMISSIONS -> Next.Stop(Why.NoPermission)
        else -> Next.Stop(Why.Other)
    }
}
