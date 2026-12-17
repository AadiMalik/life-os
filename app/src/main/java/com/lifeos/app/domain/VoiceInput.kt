package com.lifeos.app.domain

import android.content.Intent
import android.speech.RecognizerIntent
import java.util.Locale

/** Speech to text through the phone's own recognizer, asked to stay offline when it can. */
object VoiceInput {
    /** Urdu when the app is in Urdu (the parser reads Urdu script too); otherwise the phone's language. */
    fun languageTag(language: AppLanguage, phone: Locale = Locale.getDefault()): String =
        if (language == AppLanguage.Urdu || (language == AppLanguage.System && phone.language == "ur")) "ur-PK" else phone.toLanguageTag()

    fun intent(language: AppLanguage, stringResource: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag(language))
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, stringResource)
}
