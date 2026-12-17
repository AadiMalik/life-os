package com.lifeos.app.domain

enum class NoteKind {
    Text, List, Voice;

    companion object {
        fun fromName(name: String?): NoteKind = entries.firstOrNull { it.name == name } ?: Text
    }
}

/** A to-do line before it is saved. */
data class TodoLine(val text: String, val done: Boolean = false)

object Notes {
    const val MAX_ITEMS = 300
    const val MAX_TEXT = 20_000
    private val bullet = Regex("""^\s*(?:[-*•]\s*)?(?:\[( |x|X)]\s*)?""")

    /** Pasted or typed lines → to-do items: bullets and "[ ]" / "[x]" marks are understood, blank lines dropped. */
    fun linesToItems(text: String): List<TodoLine> = text.lines().mapNotNull { line ->
        val m = bullet.find(line)
        val done = m?.groupValues?.get(1)?.lowercase() == "x"
        val rest = line.substring(m?.range?.last?.plus(1) ?: 0).trim()
        rest.takeIf { it.isNotEmpty() }?.let { TodoLine(it.take(500), done) }
    }.take(MAX_ITEMS)

    /** The title shown in the list: the one given, else the first line of the text. */
    fun title(title: String, body: String): String = title.trim().ifEmpty { body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(80) }

    /** "3 of 5 done" numbers for a list. */
    fun progress(done: List<Boolean>): Pair<Int, Int> = done.count { it } to done.size

    /** Search over the title, the text and the items, ignoring case. */
    fun matches(query: String, title: String, body: String, items: List<String>): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return title.lowercase().contains(q) || body.lowercase().contains(q) || items.any { it.lowercase().contains(q) }
    }
}
