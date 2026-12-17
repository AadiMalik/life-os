package com.lifeos.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** The "when" in a spoken command, and the words left over (what to remember). */
data class WhenSpec(val date: LocalDate?, val time: LocalTime?, val repeat: Repeat, val rest: String)

/**
 * Reads day, time and repeat words in English and Roman Urdu: "kal 5 baje", "tomorrow at 8 pm",
 * "parson subah", "har roz 9 baje", "every monday", "25 dec", "25/12". Whatever is not a when-word
 * (or a filler like "mujhe", "remind me to") is kept, in the user's own spelling.
 */
object WhenWords {
    private val weekdays = mapOf(
        "monday" to DayOfWeek.MONDAY, "somwar" to DayOfWeek.MONDAY, "peer" to DayOfWeek.MONDAY, "pir" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "mangal" to DayOfWeek.TUESDAY, "mangalwar" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "budh" to DayOfWeek.WEDNESDAY, "budhwar" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "jumerat" to DayOfWeek.THURSDAY, "jumeraat" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "juma" to DayOfWeek.FRIDAY, "jumma" to DayOfWeek.FRIDAY, "jummah" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY, "hafta" to DayOfWeek.SATURDAY, "sanichar" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY, "itwar" to DayOfWeek.SUNDAY, "itwaar" to DayOfWeek.SUNDAY, "itwār" to DayOfWeek.SUNDAY,
    )
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** Words that only tie the sentence together; dropped from the leftover text. */
    private val filler = setOf("baje", "bje", "am", "pm", "a.m.", "p.m.", "o'clock", "mujhe", "muje", "mjhe", "please", "plz", "zara")

    fun read(text: String, today: LocalDate): WhenSpec {
        val raw = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val low = raw.map { it.lowercase().trim(',', '.', '!', '?', ';') }
        val used = BooleanArray(raw.size)
        var date: LocalDate? = null
        var repeat = Repeat.None
        var time: LocalTime? = null

        fun mark(i: Int, n: Int = 1) { for (k in i until minOf(raw.size, i + n)) used[k] = true }
        fun at(i: Int) = low.getOrNull(i)

        var i = 0
        while (i < low.size) {
            val w = low[i]
            val next = at(i + 1)
            when {
                (w == "har" || w == "every" || w == "each") && next != null -> {
                    when {
                        next in setOf("roz", "din", "day", "rooz") -> { repeat = Repeat.Daily; mark(i, 2) }
                        next in setOf("hafte", "haftay", "week") -> { repeat = Repeat.Weekly; mark(i, 2) }
                        next in setOf("mahine", "mahinay", "month") -> { repeat = Repeat.Monthly; mark(i, 2) }
                        next in setOf("saal", "sal", "year") -> { repeat = Repeat.Yearly; mark(i, 2) }
                        weekdays[next] != null -> { repeat = Repeat.Weekly; date = today.with(TemporalAdjusters.nextOrSame(weekdays.getValue(next))); mark(i, 2) }
                    }
                }
                w in setOf("rozana", "roozana", "daily", "everyday") -> { repeat = Repeat.Daily; mark(i) }
                w == "weekly" -> { repeat = Repeat.Weekly; mark(i) }
                w == "monthly" -> { repeat = Repeat.Monthly; mark(i) }
                w in setOf("yearly", "annually") -> { repeat = Repeat.Yearly; mark(i) }
                w == "weekdays" -> { repeat = Repeat.Weekdays; mark(i) }
                w == "aaj" || w == "today" || w == "tonight" -> { date = today; mark(i) }
                w == "kal" || w == "tomorrow" || w == "tmrw" -> { date = today.plusDays(1); mark(i) }
                w == "parson" || w == "parso" || w == "parsoon" -> { date = today.plusDays(2); mark(i) }
                w == "day" && next == "after" && at(i + 2) == "tomorrow" -> { date = today.plusDays(2); mark(i, 3) }
                (w == "agle" || w == "next") && next in setOf("hafte", "haftay", "week") -> { date = today.plusWeeks(1); mark(i, 2) }
                (w == "agle" || w == "next") && next in setOf("mahine", "month") -> { date = today.plusMonths(1); mark(i, 2) }
                (w == "agle" || w == "next" || w == "this" || w == "is") && next != null && weekdays[next] != null -> {
                    date = today.with(TemporalAdjusters.next(weekdays.getValue(next))); mark(i, 2)
                }
                weekdays[w] != null && date == null -> { date = today.with(TemporalAdjusters.nextOrSame(weekdays.getValue(w))); mark(i) }
                Regex("""\d{1,2}[/\-.]\d{1,2}([/\-.]\d{2,4})?""").matches(w) -> {
                    dayMonth(w, today)?.let { date = it; mark(i) }
                }
                Regex("""\d{1,2}(st|nd|rd|th)?""").matches(w) && next != null && month(next) != null -> {
                    val y = at(i + 2)?.takeIf { Regex("""\d{4}""").matches(it) }
                    date(w.takeWhile(Char::isDigit).toInt(), month(next)!!, y?.toInt(), today)?.let { date = it; mark(i, if (y != null) 3 else 2) }
                }
                month(w) != null && next != null && Regex("""\d{1,2}(st|nd|rd|th)?""").matches(next) -> {
                    date(next.takeWhile(Char::isDigit).toInt(), month(w)!!, null, today)?.let { date = it; mark(i, 2) }
                }
            }
            i++
        }

        // The time: "5 baje", "5:30", "8 pm", "subah 9", or a part of the day on its own.
        val joined = low.joinToString(" ")
        time = AssistantIntentParser.parseTime(joined)
        if (time != null) {
            low.forEachIndexed { k, w ->
                if (Regex("""\d{1,2}(:\d{2})?(am|pm)?""").matches(w) && (low.getOrNull(k + 1) in setOf("baje", "bje", "am", "pm", "o'clock") || w.contains(':') || w.endsWith("am") || w.endsWith("pm") || low.getOrNull(k - 1) == "at")) used[k] = true
            }
        }
        val partOfDay = mapOf("subah" to 9, "morning" to 9, "dopahar" to 14, "afternoon" to 14, "shaam" to 18, "evening" to 18, "raat" to 21, "night" to 21, "tonight" to 21)
        low.forEachIndexed { k, w -> partOfDay[w]?.let { h -> if (time == null) time = LocalTime.of(h, 0); used[k] = true } }

        val rest = raw.filterIndexed { k, _ -> !used[k] && low[k] !in filler }.joinToString(" ").trim(' ', ',', '.', '-', ':')
        return WhenSpec(date, time, repeat, rest)
    }

    private fun month(w: String): Int? {
        if (w.length < 3) return null
        val i = months.indexOf(w.take(3))
        return if (i >= 0 && (w.length == 3 || w.startsWith(monthsFull[i].take(w.length)))) i + 1 else null
    }

    private val monthsFull = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

    private fun dayMonth(w: String, today: LocalDate): LocalDate? {
        val p = w.split('/', '-', '.').map { it.toIntOrNull() ?: return null }
        return date(p[0], p[1], p.getOrNull(2)?.let { if (it < 100) 2000 + it else it }, today)
    }

    /** Day and month, in the coming year when no year is said and the day has passed. */
    private fun date(d: Int, m: Int, y: Int?, today: LocalDate): LocalDate? {
        if (m !in 1..12) return null
        val year = y ?: today.year
        val out = runCatching { LocalDate.of(year, m, d) }.getOrNull() ?: return null
        return if (y == null && out.isBefore(today)) out.plusYears(1) else out
    }
}
