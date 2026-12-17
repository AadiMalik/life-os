package com.lifeos.app.domain

/** What a scanned page is. Decides which fields are pulled out and where it is saved. */
/** [Note]: any other page (grocery list, tasks, notes); never guessed, the user picks it. */
enum class DocType { Bill, Prescription, Report, Document, Note }

data class DocGuess(val type: DocType?, val scores: Map<DocType, Int>) {
    /** True when the guess is clear enough to pre-select; the user can always change it. */
    val sure: Boolean get() = type != null
}

/**
 * Guesses the page type from its words, in English, Urdu and Roman Urdu. Each clue has a weight;
 * the best type wins only when it scores at least [MIN_SCORE] and clearly beats the runner-up,
 * otherwise nothing is pre-selected and the user picks.
 */
object DocTypes {
    const val MIN_SCORE = 4

    private val clues: Map<DocType, List<Pair<Regex, Int>>> = mapOf(
        DocType.Bill to listOf(
            w("bill") to 2, w("billing month") to 3, w("amount (payable|due)") to 3, w("payable (within|after) due date") to 4,
            w("due date") to 2, w("late payment") to 3, w("reference (no|number)") to 2, w("consumer (no|number|id)") to 3,
            w("units? consumed") to 3, w("kwh") to 2, w("meter (no|reading)") to 2, w("tariff") to 1, w("arrears") to 2,
            w("lesco|iesco|mepco|fesco|gepco|pesco|hesco|qesco|sepco|tesco|k-electric|sngpl|ssgc|ptcl|wasa|storm fiber|nayatel") to 4,
            w("electricity|gas bill|water bill|internet bill") to 2, w("gst|fpa|tv fee") to 1,
            u("بل") to 2, u("واجب الادا") to 3, u("آخری تاریخ") to 2, u("بجلی") to 2, u("گیس") to 1,
        ),
        DocType.Prescription to listOf(
            w("rx") to 3, w("tab|tabs|tablet") to 2, w("cap|caps|capsule") to 2, w("syp|syrup") to 2, w("inj|injection") to 1,
            Regex("\\b\\d+(\\.\\d+)?\\s?(mg|mcg|ml)\\b", RegexOption.IGNORE_CASE) to 2,
            w("od|bd|tds|bid|tid|qid|hs|sos|prn") to 2, Regex("\\b[01½]\\s?\\+\\s?[01½]\\s?\\+\\s?[01½]\\b") to 3,
            w("after (meal|food|breakfast|lunch|dinner)|before (meal|food|breakfast|sleep)") to 2,
            w("mbbs|fcps|mrcp|frcs|md|consultant") to 2, w("diagnosis|follow[- ]?up|advice|c/o") to 1, w("dr\\.?") to 1,
            w("subha|sham|raat|khane ke baad|khane se pehle") to 2,
            u("صبح") to 1, u("شام") to 1, u("رات") to 1, u("کھانے کے بعد") to 3, u("کھانے سے پہلے") to 3, u("گولی") to 2, u("دن") to 1,
        ),
        DocType.Report to listOf(
            w("laborator(y|ies)|lab no|pathology|patholog") to 3, w("test( name)?|investigation") to 1, w("results?") to 1,
            w("reference (range|value|interval)|normal (range|value)") to 4, w("specimen|sample (type|collected)") to 3,
            w("haemoglobin|hemoglobin|hb|wbc|rbc|platelets?|hba1c|cholesterol|triglycerides|creatinine|urea|bilirubin|alt|ast|tsh|glucose|cbc|lft|rft") to 2,
            w("g/dl|mg/dl|mmol/l|u/l|iu/l|x10") to 2, w("ultrasound|x-?ray|ct scan|mri|impression|findings") to 2,
            w("chughtai|excel labs|shaukat khanum|aga khan|idc|dr\\.? essa|citi lab") to 3, w("reported (on|by)|verified by") to 2,
        ),
        DocType.Document to listOf(
            w("cnic|identity card|national identity|nadra") to 4, w("passport") to 4, w("driving licen[cs]e|licen[cs]e no") to 4,
            w("registration (no|number|certificate)") to 3, w("vehicle|chassis( no)?|engine no") to 2, w("token tax") to 3, w("insurance|policy (no|number)|insured|premium") to 3,
            w("date of (issue|expiry|birth)|expiry|valid (till|until|upto)") to 3, w("islamic republic of pakistan|government of") to 2,
            w("father name|husband name|holder") to 2, Regex("\\b\\d{5}-\\d{7}-\\d\\b") to 4,
            u("شناختی کارڈ") to 4, u("پاسپورٹ") to 4, u("لائسنس") to 3, u("رجسٹریشن") to 3, u("بیمہ") to 3,
        ),
    )

    fun guess(text: String): DocGuess {
        val scores = clues.filterKeys { it != DocType.Note }.mapValues { (_, list) -> list.sumOf { (re, weight) -> if (re.containsMatchIn(text)) weight else 0 } }
        val ranked = scores.entries.sortedByDescending { it.value }
        val best = ranked[0]
        val second = ranked[1].value
        val type = best.key.takeIf { best.value >= MIN_SCORE && best.value >= second + 2 }
        return DocGuess(type, scores)
    }

    /** Whole word or phrase, any case. */
    private fun w(p: String) = Regex("(?<![\\p{L}\\p{N}])($p)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    /** Urdu phrase (Urdu has no letter case, and words join differently, so a plain search). */
    private fun u(p: String) = Regex(Regex.escape(p))
}
