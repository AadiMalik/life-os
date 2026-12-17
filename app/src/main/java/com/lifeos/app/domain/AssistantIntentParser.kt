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
    /** "help", "hello", "kya kar sakte ho": what the assistant can do. */
    data object Help : AssistantIntent
    data object NextAppointment : AssistantIntent
    /** "aaj kya hai", "this week": the coming days from the calendar. */
    data object Agenda : AssistantIntent
    /** Blood group, allergies, conditions of [name] (null: the user, or everyone). */
    data class FamilyInfo(val name: String?) : AssistantIntent
    data object MedicineStock : AssistantIntent
    data object Spending : AssistantIntent
    data object DocumentsExpiring : AssistantIntent
    data object Birthdays : AssistantIntent
    data object VaccinesDue : AssistantIntent
    data object NextPrayer : AssistantIntent
    /** "note likho doodh lana": a new text note with [text]. */
    data class AddNote(val text: String) : AssistantIntent
    /** "settings kholo": a screen to open. */
    data class Open(val screen: Screen) : AssistantIntent
    data object DateTime : AssistantIntent
    /** "kal 5 baje doctor yaad dilana", "remind me every day at 9 to water plants". */
    data class AddReminder(val what: String, val date: java.time.LocalDate?, val time: LocalTime?, val repeat: Repeat) : AssistantIntent
    /** "doctor wala reminder hatao", "delete reminder plants". */
    data class RemoveReminder(val what: String) : AssistantIntent
    /** "task add karo report bhejna kal". */
    data class AddTask(val what: String, val date: java.time.LocalDate?) : AssistantIntent
    /** "doodh aur anday grocery mein dalo", "add rice to shopping list". */
    data class AddGrocery(val items: List<String>) : AssistantIntent
    /** "grocery se doodh hatao". */
    data class RemoveGrocery(val items: List<String>) : AssistantIntent
    /** "appointment add karo": shown where to add it (it needs a family member and a time). */
    data object AddAppointment : AssistantIntent
    data class Unknown(val text: String) : AssistantIntent

    enum class Screen { Settings, Calendar, Health, Chat, Notes, Money, Prayer, Emergency, Things, Backup, Home }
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
        "رات" to "raat", "نوٹ" to "note", "لکھو" to "likho", "کھولو" to "kholo", "نماز" to "namaz", "اپائنٹمنٹ" to "appointment",
        "خرچہ" to "kharcha", "خرچ" to "kharch", "سالگرہ" to "salgirah", "ٹیکہ" to "teeka", "ٹیکے" to "teeke", "وقت" to "waqt", "تاریخ" to "tareekh",
        "آج" to "aaj", "مدد" to "madad", "سلام" to "salam", "بلڈ" to "blood", "گروپ" to "group", "الرجی" to "allergy", "شام" to "shaam", "دوپہر" to "dopahar", "صبح" to "subah", "امی" to "ammi", "ابو" to "abbu",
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

    fun parse(input: String, today: java.time.LocalDate = java.time.LocalDate.now()): AssistantIntent {
        val t = normalize(input)
        if (t.isEmpty()) return AssistantIntent.Unknown(input)
        val w = words(t)

        noteText(input)?.let { return AssistantIntent.AddNote(it) }
        changeThings(input, t, w, today)?.let { return it }
        openScreen(w)?.let { return it }

        val video = has(w, "video")
        callTarget(t, w)?.let { return AssistantIntent.CallContact(it, video) }

        return when {
            has(w, *CALLED) -> AssistantIntent.WhoCalled
            has(w, "message", "msg", "sms", "whatsapp", "inbox") -> AssistantIntent.ReadMessages
            has(w, "stock", "refill", "khatam") -> AssistantIntent.MedicineStock
            has(w, "blood group", "allergy", "allergies", "condition", "conditions", "bimari") -> AssistantIntent.FamilyInfo(owner(w))
            has(w, "medicine", "dawai", "dawa", "tablet", "goli", "dose") -> AssistantIntent.MedicineReminder(parseTime(t))
            has(w, "bill", "bijli", "electricity") -> AssistantIntent.BillsDue
            has(w, "scan") -> AssistantIntent.OpenScan
            has(w, "report", "test result", "lab") -> AssistantIntent.LastReport
            has(w, "sugar", "glucose") -> AssistantIntent.LastVital(VitalType.Sugar)
            has(w, "bp", "blood pressure", "pressure") -> AssistantIntent.LastVital(VitalType.BloodPressure)
            has(w, "weight", "wazan", "wazn") -> AssistantIntent.LastVital(VitalType.Weight)
            has(w, "appointment", "checkup", "doctor visit", "clinic") -> AssistantIntent.NextAppointment
            has(w, "vaccine", "vaccination", "teeka", "teeke", "tika", "tike") -> AssistantIntent.VaccinesDue
            has(w, "birthday", "salgirah", "saalgirah") -> AssistantIntent.Birthdays
            has(w, "expire", "expiry", "expires", "expiring", "passport", "license", "licence", "cnic", "document", "documents") -> AssistantIntent.DocumentsExpiring
            has(w, "namaz", "prayer", "azan", "azaan", "fajr", "zuhr", "dhuhr", "asr", "maghrib", "isha") -> AssistantIntent.NextPrayer
            has(w, "kharcha", "kharch", "kharchay", "spend", "spent", "spending", "expense", "expenses", "budget", "paisa", "paise", "income") -> AssistantIntent.Spending
            has(w, "aaj kya", "today", "agenda", "schedule", "plan", "is hafte", "this week", "upcoming", "kal kya") -> AssistantIntent.Agenda
            has(w, "time", "waqt", "kitne baje", "date", "tareekh", "din kya", "konsa din", "kaunsa din") -> AssistantIntent.DateTime
            has(w, "help", "madad", "hello", "hi", "hey", "salam", "assalam", "assalamualaikum", "aoa", "kya kar sakte", "what can you") -> AssistantIntent.Help
            else -> AssistantIntent.Unknown(input)
        }
    }

    private val CALLED = arrayOf("who called", "kis ki call", "kisne call", "kis ne call", "missed call", "call aayi", "call ai", "call aai")

    private fun words(t: String) = t.split(Regex("[^\\p{L}\\p{N}:]+")).filter { it.isNotEmpty() }

    /** A word matches itself or its plural ("bills", "messages"). */
    private fun same(word: String, key: String) = word == key || word == key + "s" || word == key + "es"

    /** True when one of [keys] (one or more words) appears as whole words in [w]. */
    private fun has(w: List<String>, vararg keys: String) = keys.any { k ->
        val parts = k.split(' ')
        (0..w.size - parts.size).any { i -> parts.indices.all { j -> same(w[i + j], parts[j]) } }
    }

    private val NOTE = Regex("""^\s*(?:note\b\s*(?:likho|likh\s*do|karo|bana\s*do|down|this)?|remember\b(?:\s+that)?|yaad\s+rakho|نوٹ\s*(?:لکھو|لکھ\s*دو)?)\s*[:,\-،]?\s*""", RegexOption.IGNORE_CASE)

    /** "note likho doodh lana", "note: call Bilal", "yaad rakho ..." → the note's text, as typed. */
    private fun noteText(raw: String): String? {
        val m = NOTE.find(raw) ?: return null
        val text = raw.substring(m.range.last + 1).trim()
        if (text.isEmpty() || words(normalize(text)).all { it in OPEN_WORDS }) return null
        return text
    }

    private val OPEN_WORDS = setOf("open", "kholo", "khol", "do", "dikhao")

    private val screens = listOf(
        AssistantIntent.Screen.Settings to arrayOf("settings", "setting"),
        AssistantIntent.Screen.Calendar to arrayOf("calendar", "calender"),
        AssistantIntent.Screen.Health to arrayOf("health", "sehat"),
        AssistantIntent.Screen.Chat to arrayOf("chat", "chats"),
        AssistantIntent.Screen.Notes to arrayOf("notes", "note"),
        AssistantIntent.Screen.Money to arrayOf("money", "hisaab", "hisab"),
        AssistantIntent.Screen.Prayer to arrayOf("prayer", "namaz"),
        AssistantIntent.Screen.Emergency to arrayOf("emergency", "sos"),
        AssistantIntent.Screen.Things to arrayOf("things", "cheezen", "cheezain"),
        AssistantIntent.Screen.Backup to arrayOf("backup"),
        AssistantIntent.Screen.Home to arrayOf("home"),
    )

    /** "open settings", "settings kholo", "go to calendar" → that screen. */
    private fun openScreen(w: List<String>): AssistantIntent? {
        if (!has(w, "open", "kholo", "khol", "go to", "le chalo")) return null
        if (has(w, "scan", "camera")) return AssistantIntent.OpenScan
        val s = screens.firstOrNull { (_, keys) -> keys.any { k -> w.any { it == k } } }?.first ?: return null
        return AssistantIntent.Open(s)
    }

    /** "ammi ka blood group" → "Ammi"; "mera blood group" → null. */
    private fun owner(w: List<String>): String? {
        val i = w.indexOfFirst { it == "ka" || it == "ki" || it == "ke" || it == "ko" }
        if (i <= 0) return null
        val name = w.subList(0, i).filter { it !in setOf("mera", "meri", "mere", "my", "what", "is", "kya", "hai") }
        return name.takeIf { it.isNotEmpty() }?.joinToString(" ")?.titleCase()
    }

    /** "call ammi", "ammi ko call karo", "video call bilal" → the contact name. */
    private fun callTarget(t: String, w: List<String>): String? {
        if (w.none { it == "call" || it == "phone" }) return null
        if (has(w, *CALLED)) return null
        Regex("""^(.+?)\s+ko\s+(video\s+)?(call|phone)""").find(t)?.let { return it.groupValues[1].trim().titleCase() }
        Regex("""(?:call|phone)\s+(?:to\s+)?([\p{L} ]+)$""").find(t)?.let {
            val name = it.groupValues[1].trim().split(' ').filter { x -> x !in setOf("karo", "kar", "do", "please", "now", "abhi") }.joinToString(" ")
            if (name.isNotEmpty()) return name.titleCase()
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
                    val night = has(words(t), "raat", "shaam", "dopahar", "dopehar", "evening", "night")
                    val morning = has(words(t), "subah", "morning")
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

    private val REMOVE = arrayOf("hatao", "hata", "hatado", "remove", "delete", "cancel", "mitao", "mita", "nikalo", "nikal", "band", "khatam")
    private val ADD = arrayOf("add", "dalo", "daal", "daalo", "dal", "likho", "likh", "shamil", "banao", "bana", "create", "new", "naya", "nayi", "lagao", "laga", "set", "rakho")
    private val GROCERY = arrayOf("grocery", "sauda", "sauday", "shopping", "saman", "samaan", "groceries")
    private val MEDICINE_WORDS = setOf("medicine", "medicines", "dawai", "dawa", "tablet", "tablets", "goli", "dose", "ki", "ka", "ammi", "abbu", "meri", "mera", "lena", "khana", "raat", "subah", "shaam")
    private val TASK = arrayOf("task", "todo", "to-do", "kaam")

    /** Words around the thing itself ("reminder lagao", "list mein", "add karo"), dropped from what is saved. */
    private val COMMAND_WORDS = setOf(
        "remind", "reminder", "reminders", "alarm", "yaad", "dilana", "dila", "dilao", "dilaana", "karwana", "set", "add", "lagao", "laga", "lga", "karo", "kar", "kro", "kr", "do", "dena",
        "me", "mujhe", "muje", "to", "that", "about", "for", "a", "an", "the", "ke", "k", "keh", "please", "plz", "new", "naya", "nayi", "bana", "banao",
        "hai", "he", "hain", "wala", "wali", "wale", "ka", "ki", "my", "mera", "meri", "mere", "at", "on", "by", "ko",
    ) + GROCERY + TASK + REMOVE + ADD + setOf("list", "mein", "main", "me", "in", "into", "from", "se", "item", "items", "aur")

    /** Trims command words from both ends, keeping the user's own spelling in between. */
    private fun core(raw: String): String {
        val tokens = raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.toMutableList()
        fun key(s: String) = normalize(s).trim(',', '.', '!', '?', ':', ';')
        while (tokens.isNotEmpty() && key(tokens.first()) in COMMAND_WORDS) tokens.removeAt(0)
        while (tokens.isNotEmpty() && key(tokens.last()) in COMMAND_WORDS) tokens.removeAt(tokens.size - 1)
        return tokens.joinToString(" ").trim(' ', ',', '.', ':', '-')
    }

    /** "doodh, anday aur cheeni" → three items. */
    private fun items(raw: String): List<String> = core(raw).split(Regex("""\s*(?:,|،|\band\b|\baur\b|&|\+)\s*""", RegexOption.IGNORE_CASE))
        .map { core(it) }.filter { it.isNotBlank() }.map { it.replaceFirstChar(Char::uppercase) }.distinct()

    /** Commands that add or remove something: reminders, tasks, grocery items, appointments. */
    private fun changeThings(raw: String, t: String, w: List<String>, today: java.time.LocalDate): AssistantIntent? {
        val reminder = has(w, "remind", "reminder", "alarm", "yaad dila", "yaad dilana", "yaad dilao", "yaad karwana")
        if (reminder && has(w, *REMOVE)) return AssistantIntent.RemoveReminder(core(raw))
        if (reminder) {
            val spec = WhenWords.read(raw, today)
            val what = core(spec.rest)
            // "medicine yaad dilana" alone: doses are set on the medicine itself, where the dose is checked.
            if (what.isNotBlank() && words(normalize(what)).all { it in MEDICINE_WORDS }) return AssistantIntent.MedicineReminder(spec.time)
            return AssistantIntent.AddReminder(what, spec.date, spec.time, spec.repeat)
        }
        if (has(w, *GROCERY)) {
            if (has(w, *REMOVE)) return AssistantIntent.RemoveGrocery(items(raw))
            if (has(w, *ADD) || has(w, "mein", "me", "to", "in")) return AssistantIntent.AddGrocery(items(raw))
        }
        if (has(w, *TASK) && has(w, *ADD)) {
            val spec = WhenWords.read(raw, today)
            return AssistantIntent.AddTask(core(spec.rest), spec.date)
        }
        if (has(w, "appointment") && has(w, *ADD)) return AssistantIntent.AddAppointment
        return null
    }
}
