package com.lifeos.app.domain

/** App language chosen in Settings. [System] follows the phone. */
enum class AppLanguage(val tag: String, val label: String) {
    System("", "Phone language"),
    English("en", "English"),
    Urdu("ur", "اردو"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag && it != System } ?: System
    }
}

object DisplaySettings {
    /** How much bigger text gets in elder mode. */
    const val ELDER_FONT_SCALE = 1.3f
    private const val MAX_FONT_SCALE = 2f

    /** Font scale to use: the phone's own setting, enlarged in elder mode, never above 2x. */
    fun fontScale(systemScale: Float, elderMode: Boolean): Float =
        if (elderMode) (systemScale * ELDER_FONT_SCALE).coerceAtMost(MAX_FONT_SCALE) else systemScale
}
