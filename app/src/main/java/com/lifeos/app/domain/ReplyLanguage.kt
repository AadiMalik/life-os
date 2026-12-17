package com.lifeos.app.domain

import java.util.Locale

/** The language the assistant answers in (Settings → Assistant), separate from the app language. */
enum class ReplyLanguage {
    /** Same as the app. */
    App,
    English,
    /** Urdu written in English letters ("Aap ki agli dawai 8 baje hai"). */
    RomanUrdu,
    Urdu;

    /** The locale the assistant's strings are read in; null means the app's own. */
    fun locale(): Locale? = when (this) {
        App -> null
        English -> Locale.ENGLISH
        RomanUrdu -> ROMAN_URDU
        Urdu -> Locale("ur")
    }

    companion object {
        /** values-b+ur+Latn holds the Roman Urdu answers. */
        val ROMAN_URDU: Locale = Locale.Builder().setLanguage("ur").setScript("Latn").build()
        fun fromKey(k: String?) = entries.firstOrNull { it.name == k } ?: App
    }
}
