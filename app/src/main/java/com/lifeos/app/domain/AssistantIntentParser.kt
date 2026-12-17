package com.lifeos.app.domain

import java.time.LocalTime

/** What the user asked the assistant to do. Parsed fully offline. */
sealed interface AssistantIntent {
    data object WhoCalled : AssistantIntent
    data object ReadMessages : AssistantIntent
    data class CallContact(val name: String, val video: Boolean) : AssistantIntent
    data class MedicineReminder(val time: LocalTime?) : AssistantIntent
    data object BillsDue : AssistantIntent
    data object OpenScan : AssistantIntent
    data object LastReport : AssistantIntent
    /** "sugar kitni thi", "last BP": the newest reading of [type]. */
    data class LastVital(val type: VitalType) : AssistantIntent
    data class Unknown(val text: String) : AssistantIntent
}

/**
 * A small rule-based parser for English and Roman Urdu commands. It runs before
 * (and without) any on-device language model, so common commands work on every phone.
 */
object AssistantIntentParser {

    /** Urdu-script words (what an Urdu speech recognizer writes) → the Roman words the rules know. */
    private val urdu = mapOf(
        "کس" to "kis", "نے" to "ne", "کی" to "ki", "کا" to "ka", "کال" to "call", "مسڈ" to "missed", "آئی" to "aayi",
        "پیغام" to "message", "پیغامات" to "messages", "میسج" to "message", "میسجز" to "messages",
        "دوا" to "dawa", "دوائی" to "dawai", "گولی" to "goli", "بل" to "bill", "بلز" to "bills", "بلوں" to "bills",
        "اسکین" to "scan", "سکین" to "scan", "رپورٹ" to "report", "شوگر" to "sugar", "وزن" to "wazan",
        "کو" to "ko", "ویڈیو" to "video", "کرو" to "karo", "کریں" to "karo", "بجے" to "baje",
        "رات" to "raat", "شام" to "shaam", "دوپہر" to "dopahar", "صبح" to "subah", "امی" to "ammi", "ابو" to "abbu",
    )

    /** Lower case, Latin digits, Urdu words in Roman letters. */
    fun normalize(input: String): String {
        var t = input.lowercase().trim().map { c ->
            when (c) {
                in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                '؟', '۔', '،' -> ' '
                else -> c
            }
        }.joinToString("")
        t = t.replace("بی پی", "bp").replace("بلڈ پریشر", "blood pressure")
        return t.split(Regex("\\s+")).joinToString(" ") { urdu[it] ?: it }.trim()
    }

    fun parse(input: String): AssistantIntent {
        val t = normalize(input)
        if (t.isEmpty()) return AssistantIntent.Unknown(input)

        val video = "video" in t
        callTarget(t)?.let { return AssistantIntent.CallContact(it, video) }

        return when {
            has(t, "who called", "kis ki call", "kisne call", "kis ne call", "missed call", "call aayi", "call ai") -> AssistantIntent.WhoCalled
            has(t, "message", "msg", "sms") -> AssistantIntent.ReadMessages
            has(t, "medicine", "dawai", "dawa", "tablet", "goli") -> AssistantIntent.MedicineReminder(parseTime(t))
            has(t, "bill") -> AssistantIntent.BillsDue
            has(t, "scan") -> AssistantIntent.OpenScan
            has(t, "report", "test result") -> AssistantIntent.LastReport
            has(t, "sugar", "glucose") -> AssistantIntent.LastVital(VitalType.Sugar)
            has(t, "bp", "blood pressure") -> AssistantIntent.LastVital(VitalType.BloodPressure)
            has(t, "weight", "wazan", "wazn") -> AssistantIntent.LastVital(VitalType.Weight)
            else -> AssistantIntent.Unknown(input)
        }
    }

    private fun has(t: String, vararg words: String) = words.any { it in t }

    /** "call ammi", "ammi ko call karo", "video call bilal" → the contact name. */
    private fun callTarget(t: String): String? {
        if ("call" !in t) return null
        if (has(t, "who called", "kis ki call", "kisne call", "kis ne call", "missed call", "call aayi", "call ai")) return null
        Regex("""^(.+?)\s+ko\s+(video\s+)?call""").find(t)?.let { return it.groupValues[1].trim().titleCase() }
        Regex("""call\s+(?:to\s+)?([a-z][a-z ]*)$""").find(t)?.let {
            val name = it.groupValues[1].removePrefix("karo").trim()
            if (name.isNotEmpty() && name != "karo") return name.titleCase()
        }
        return null
    }

    /** "2 baje", "2 pm", "14:30", "8 am", "raat 10 baje" → a time. */
    fun parseTime(t: String): LocalTime? {
        Regex("""(\d{1,2}):(\d{2})""").find(t)?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
            if (h in 0..23 && m in 0..59) return LocalTime.of(h, m)
        }
        Regex("""(\d{1,2})\s*(am|pm|baje)""").find(t)?.let {
            var h = it.groupValues[1].toInt()
            if (h !in 1..12 && it.groupValues[2] != "baje") return null
            when (it.groupValues[2]) {
                "pm" -> if (h < 12) h += 12
                "am" -> if (h == 12) h = 0
                "baje" -> {
                    val night = has(t, "raat", "shaam", "dopahar", "dopehar", "evening", "night")
                    val morning = has(t, "subah", "morning")
                    if (night && h < 12) h += 12
                    else if (!morning && h in 1..6) h += 12 // "2 baje" usually means afternoon
                }
            }
            if (h in 0..23) return LocalTime.of(h, 0)
        }
        return null
    }

    private fun String.titleCase() = split(' ').filter { it.isNotBlank() }
        .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
