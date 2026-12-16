package com.lifeos.app.data.prefs

import android.content.Context
import android.content.res.Configuration
import com.lifeos.app.domain.AppLanguage
import java.util.Locale

/**
 * The chosen app language. Kept in SharedPreferences (not DataStore) because it must be
 * read synchronously in `attachBaseContext`, before the screen is created.
 */
object LanguageStore {
    private const val FILE = "app_language"
    private const val KEY = "tag"

    fun get(context: Context): AppLanguage =
        AppLanguage.fromTag(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

    fun set(context: Context, language: AppLanguage) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, language.tag).apply()
    }

    /** Returns [base] with the chosen language (and its text direction) applied. */
    fun wrap(base: Context): Context {
        val language = get(base)
        if (language == AppLanguage.System) return base
        val locale = Locale.forLanguageTag(language.tag)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }
}
