package com.lifeos.app.domain

import org.json.JSONObject

/** "Hey Life": the wake word, heard offline while the app is open. */
object Hotword {
    /** Vosk's small English model (Apache 2.0), about 40 MB, downloaded once. */
    const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    const val MODEL_DIR = "vosk-model-small-en-us-0.15"
    const val MODEL_BYTES = 41_205_931L
    val PHRASES = listOf("hey life", "hi life", "hello life")
    /** The recognizer only chooses between these, which keeps it fast and avoids false wakes. */
    val GRAMMAR: String = (PHRASES + "[unk]").joinToString(",", "[", "]") { "\"$it\"" }
    /** Below this battery level (and not charging) it stops listening. */
    const val MIN_BATTERY = 20

    /** A Vosk result ({"text": ...} or {"partial": ...}) says the wake word. */
    fun heard(json: String): Boolean = runCatching {
        val o = JSONObject(json)
        matches(o.optString("text").ifEmpty { o.optString("partial") })
    }.getOrDefault(false)

    fun matches(text: String): Boolean {
        val t = text.lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex(" +"), " ").trim()
        return PHRASES.any { t == it || t.endsWith(" $it") || t.startsWith("$it ") || t.contains(" $it ") }
    }

    /** Listen only when it can help and costs little. */
    fun shouldListen(
        enabled: Boolean, modelReady: Boolean, micAllowed: Boolean, appInFront: Boolean,
        busy: Boolean, powerSave: Boolean, batteryPercent: Int, charging: Boolean,
    ): Boolean = enabled && modelReady && micAllowed && appInFront && !busy && !powerSave && (charging || batteryPercent >= MIN_BATTERY)

    /** Zip entries must stay inside the folder they are unpacked to. */
    fun safeEntry(name: String): Boolean = name.isNotBlank() && !name.startsWith("/") && !name.startsWith("\\") && name.split('/', '\\').none { it == ".." }
}
