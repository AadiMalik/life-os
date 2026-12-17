package com.lifeos.app.domain

/**
 * The optional on-device language model: when a phone can run it, and what it is told.
 * It only gets facts from the user's own data, is told to answer from them alone, and
 * never to give medical advice. Without a model (lite mode) the rule-based assistant answers.
 */
object LocalAi {
    /** Smaller phones stay in lite mode: a 1B model needs about 1.5 GB free while answering. */
    const val MIN_RAM_BYTES = 5_500_000_000L
    const val MAX_FACTS = 60
    const val MAX_QUESTION = 300

    fun capable(totalRamBytes: Long, abis: List<String>): Boolean = totalRamBytes >= MIN_RAM_BYTES && "arm64-v8a" in abis

    /** Question words that ask for a medical decision get a fixed reply instead of the model's. */
    private val medicalDecision = Regex(
        "\\b(should i (take|stop|increase|decrease|double|skip)|how much .*(take|dose)|stop (taking|my)|increase (the )?dose|kam kar(un|oon)|band kar(un|oon)|zyada (le|khaa?)|diagnos|kya bimari|which medicine|kaun si dawai)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun asksForMedicalAdvice(question: String): Boolean = medicalDecision.containsMatchIn(question)

    /** A Gemma-style chat prompt; other instruction models read it fine too. */
    fun prompt(facts: List<String>, question: String, urdu: Boolean, reply: ReplyLanguage = ReplyLanguage.App): String {
        val rules = buildString {
            appendLine("You are Life OS, a helpful assistant inside a family health and life app.")
            appendLine("Answer ONLY from the facts below. If the facts do not say, reply that you do not know from the saved data.")
            appendLine("Never give medical advice, diagnoses or dose changes; for those say to ask their doctor.")
            appendLine("Keep it short: at most 3 sentences.")
            appendLine(
                when {
                    reply == ReplyLanguage.RomanUrdu -> "Reply in Roman Urdu (Urdu written in English letters)."
                    reply == ReplyLanguage.English -> "Reply in English."
                    urdu || reply == ReplyLanguage.Urdu -> "Reply in Urdu script."
                    else -> "Reply in the language of the question (English or Roman Urdu)."
                },
            )
            appendLine()
            appendLine("Facts (today is the first line):")
            facts.take(MAX_FACTS).forEach { appendLine("- " + it.replace('\n', ' ').take(200)) }
        }
        return "<start_of_turn>user\n" + rules + "\nQuestion: " + question.trim().take(MAX_QUESTION) + "<end_of_turn>\n<start_of_turn>model\n"
    }

    /** Model output without template tokens and trailing junk, cut to a readable size. */
    fun clean(raw: String): String = raw.replace("<end_of_turn>", "").replace("<start_of_turn>", "").replace("model\n", "").trim().take(800)
}
