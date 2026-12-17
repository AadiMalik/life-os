package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Fields pulled out of a scanned page. Every value is a suggestion the user checks before saving. */
sealed interface Extracted {
    data class Bill(
        val company: String? = null,
        val kind: String? = null,
        val reference: String? = null,
        val amount: Long? = null,
        val amountAfterDue: Long? = null,
        val dueDate: LocalDate? = null,
        val month: YearMonth? = null,
    ) : Extracted

    data class Prescription(val doctor: String? = null, val medicines: List<RxMedicine> = emptyList()) : Extracted

    /** A list or note: its lines as read, bullets and numbers removed. */
    data class Text(val lines: List<String>) : Extracted

    data class Report(val lab: String? = null, val title: String? = null, val date: LocalDate? = null) : Extracted

    data class Document(
        val kind: String? = null,
        val number: String? = null,
        val name: String? = null,
        val issued: LocalDate? = null,
        val expiry: LocalDate? = null,
    ) : Extracted
}

/**
 * One medicine line of a prescription. [times] are only a suggestion from the frequency
 * (e.g. "1+0+1" or "BD" -> 8:00 and 20:00); nothing is saved until the user confirms it.
 */
data class RxMedicine(
    val name: String,
    val dose: String = "",
    val form: String = "",
    val times: List<LocalTime> = emptyList(),
    val instructions: String = "",
    val days: Int? = null,
)

object ScanDates {
    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6, "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
        "جنوری" to 1, "فروری" to 2, "مارچ" to 3, "اپریل" to 4, "مئی" to 5, "جون" to 6, "جولائی" to 7, "اگست" to 8, "ستمبر" to 9, "اکتوبر" to 10, "نومبر" to 11, "دسمبر" to 12,
    )
    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sept|sep|oct|nov|dec)[a-z]*\\.?|جنوری|فروری|مارچ|اپریل|مئی|جون|جولائی|اگست|ستمبر|اکتوبر|نومبر|دسمبر"
    private val numeric = Regex("(?<!\\d)(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")
    private val iso = Regex("(?<!\\d)(\\d{4})-(\\d{1,2})-(\\d{1,2})(?!\\d)")
    private val dayMonth = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-/.,]*($MON)[\\s\\-/.,]*(\\d{4}|\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)
    private val monthDay = Regex("(?<![\\p{L}])($MON)[\\s\\-/.,]*(\\d{1,2})(?:st|nd|rd|th)?[\\s,]+(\\d{4})(?!\\d)", RegexOption.IGNORE_CASE)
    private val monthYear = Regex("(?<![\\p{L}])($MON)[\\s\\-/.,']*(\\d{4}|\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)

    private fun year(y: String) = y.toInt().let { if (y.length == 2) 2000 + it else it }
    private fun month(m: String) = months[m.lowercase(Locale.ENGLISH).trimEnd('.').let { if (it.length > 3 && it !in months) it.take(3) else it }]
    private fun date(y: Int, m: Int?, d: Int) = m?.let { runCatching { LocalDate.of(y, it, d) }.getOrNull() }

    /** All dates in [text], in order. Day comes before month, as written in Pakistan. */
    fun all(text: String): List<LocalDate> {
        val found = mutableListOf<Pair<Int, LocalDate>>()
        val taken = mutableListOf<IntRange>()
        fun add(r: MatchResult, d: LocalDate?) {
            if (d == null || taken.any { it.first <= r.range.last && r.range.first <= it.last }) return
            taken += r.range; found += r.range.first to d
        }
        iso.findAll(text).forEach { add(it, date(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())) }
        dayMonth.findAll(text).forEach { add(it, date(year(it.groupValues[4]), month(it.groupValues[2]), it.groupValues[1].toInt())) }
        monthDay.findAll(text).forEach { add(it, date(year(it.groupValues[4]), month(it.groupValues[1]), it.groupValues[3].toInt())) }
        numeric.findAll(text).forEach { add(it, date(year(it.groupValues[3]), it.groupValues[2].toInt(), it.groupValues[1].toInt())) }
        return found.sortedBy { it.first }.map { it.second }
    }

    fun first(text: String): LocalDate? = all(text).firstOrNull()

    fun monthOf(text: String): YearMonth? = monthYear.find(text)?.let { m -> month(m.groupValues[1])?.let { YearMonth.of(year(m.groupValues[3]), it) } }

    fun format(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
}

object ScanFields {
    fun extract(type: DocType, text: String, today: LocalDate = LocalDate.now()): Extracted = when (type) {
        DocType.Bill -> bill(text)
        DocType.Prescription -> prescription(text)
        DocType.Report -> report(text)
        DocType.Document -> document(text, today)
        DocType.Note -> Extracted.Text(listLines(text))
    }

    /** "1. Milk", "- eggs", "• Bread", "☐ call Bilal" → "Milk", "eggs", "Bread", "call Bilal". */
    fun listLines(text: String): List<String> = text.lines()
        .map { it.trim().replace(Regex("""^(?:[-•*·▪●○◦☐☑✓✔□■]+|\(?\d{1,3}[.)\-:]|[a-zA-Z][.)])\s*"""), "").trim() }
        .filter { it.isNotEmpty() }

    private val lines: (String) -> List<String> = { t -> t.lines().map { it.trim() }.filter { it.isNotEmpty() } }

    /** Finds the first line matching [label] and returns the text after the label, or the next line if nothing follows it. */
    private fun valueAfter(ls: List<String>, label: Regex, pick: (String) -> String?): String? {
        ls.forEachIndexed { i, l ->
            val m = label.find(l) ?: return@forEachIndexed
            pick(l.substring(m.range.last + 1))?.let { return it }
            ls.getOrNull(i + 1)?.let { next -> pick(next)?.let { return it } }
        }
        return null
    }

    // ---- Bills ----

    private val companies = listOf(
        "LESCO" to "Electricity", "IESCO" to "Electricity", "MEPCO" to "Electricity", "FESCO" to "Electricity", "GEPCO" to "Electricity",
        "PESCO" to "Electricity", "HESCO" to "Electricity", "QESCO" to "Electricity", "SEPCO" to "Electricity", "TESCO" to "Electricity",
        "K-Electric" to "Electricity", "SNGPL" to "Gas", "SSGC" to "Gas", "PTCL" to "Phone & internet", "Nayatel" to "Internet",
        "StormFiber" to "Internet", "Storm Fiber" to "Internet", "WASA" to "Water",
    )
    private val money = Regex("(?:rs\\.?|pkr|روپے)?\\s*(\\d{1,3}(?:,\\d{3})+|\\d{1,7})(?:\\.\\d{1,2})?\\s*(?:/-)?", RegexOption.IGNORE_CASE)

    fun amountIn(s: String): Long? = money.findAll(s)
        .filter { m -> m.value.contains(Regex("rs|pkr|روپے|,|/-", RegexOption.IGNORE_CASE)) || m.groupValues[1].length in 3..6 }
        .mapNotNull { it.groupValues[1].replace(",", "").toLongOrNull() }
        .firstOrNull { it in 1..9_999_999 }

    fun bill(text: String): Extracted.Bill {
        val ls = lines(text)
        val company = companies.firstOrNull { (name, _) -> Regex("(?<![A-Za-z])${Regex.escape(name)}(?![A-Za-z])", RegexOption.IGNORE_CASE).containsMatchIn(text) }
        val kind = company?.second ?: when {
            Regex("electric|بجلی", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Electricity"
            Regex("\\bgas\\b|گیس", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Gas"
            Regex("water|پانی", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Water"
            Regex("internet|broadband|fiber", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Internet"
            else -> null
        }
        val reference = valueAfter(ls, Regex("ref(erence)?\\.?\\s*(no|number|#)?\\.?|consumer\\s*(no|number|id)|account\\s*(no|number)|customer\\s*id", RegexOption.IGNORE_CASE)) { s ->
            Regex("\\d[\\d\\s-]{6,}\\d").find(s)?.value?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.count(Char::isDigit) >= 7 }
        }
        val afterLabel = Regex("(payable|amount)\\s*after\\s*due\\s*date|after\\s*due\\s*date|late\\s*payment\\s*(amount|surcharge)?|بعد\\s*از\\s*آخری\\s*تاریخ", RegexOption.IGNORE_CASE)
        val amountLabel = Regex("payable\\s*within\\s*due\\s*date|amount\\s*(payable|due)|net\\s*(amount|payable)|total\\s*(amount|payable|due)?|bill\\s*amount|واجب\\s*الادا|کل\\s*رقم|رقم", RegexOption.IGNORE_CASE)
        val nonAfter = ls.filter { !afterLabel.containsMatchIn(it) }
        val amount = valueAfter(nonAfter, amountLabel) { amountIn(it.replace(Regex("\\d{1,2}[-/.][\\p{L}\\d]{2,9}[-/.]\\d{2,4}"), " "))?.toString() }?.toLong()
        val after = valueAfter(ls, afterLabel) { amountIn(it.replace(Regex("\\d{1,2}[-/.][\\p{L}\\d]{2,9}[-/.]\\d{2,4}"), " "))?.toString() }?.toLong()
        val due = valueAfter(ls, Regex("due\\s*date|last\\s*date|pay\\s*by|آخری\\s*تاریخ", RegexOption.IGNORE_CASE)) { ScanDates.first(it)?.toString() }?.let(LocalDate::parse)
        val month = valueAfter(ls, Regex("bill(ing)?\\s*month|month", RegexOption.IGNORE_CASE)) { ScanDates.monthOf(it)?.toString() }?.let(YearMonth::parse)
        return Extracted.Bill(company?.first, kind, reference, amount, after?.takeIf { it != amount }, due, month)
    }

    // ---- Prescriptions ----

    private val form = Regex("^(?:\\d+[.)]\\s*)?(tab|tabs|tablet|cap|caps|capsule|syp|syrup|susp|suspension|inj|injection|drops?|gel|cream|oint|ointment|sachet|inh|inhaler)\\.?\\s+", RegexOption.IGNORE_CASE)
    private val doseRe = Regex("(\\d+(?:\\.\\d+)?\\s?(?:mg|mcg|g|ml|iu|units?|%))(?![a-z])", RegexOption.IGNORE_CASE)
    private val pattern = Regex("(?<![\\d+])([01½]|1/2)\\s?\\+\\s?([01½]|1/2)\\s?\\+\\s?([01½]|1/2)(?![\\d+])")

    private val MORNING = LocalTime.of(8, 0)
    private val NOON = LocalTime.of(14, 0)
    private val NIGHT = LocalTime.of(20, 0)

    /** Suggested times from how often a medicine is taken. */
    fun timesFor(line: String): List<LocalTime> {
        pattern.find(line)?.let { m ->
            val slots = listOf(MORNING, NOON, NIGHT)
            return (1..3).filter { m.groupValues[it] != "0" }.map { slots[it - 1] }
        }
        fun has(p: String) = Regex("(?<![\\p{L}])($p)(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(line)
        val urdu = buildList {
            if (line.contains("صبح") || has("subha|subah|morning")) add(MORNING)
            if (line.contains("دوپہر") || has("dopehar|dopahar|noon|afternoon")) add(NOON)
            if (line.contains("شام") || line.contains("رات") || has("sham|raat|night|evening")) add(NIGHT)
        }
        return when {
            has("qid|4 times( a day)?|char bar") -> listOf(MORNING, LocalTime.of(12, 0), LocalTime.of(16, 0), NIGHT)
            has("tds|tid|thrice( a day)?|3 times( a day)?|teen bar") -> listOf(MORNING, NOON, NIGHT)
            has("bd|bid|twice( a day)?|2 times( a day)?|do bar") -> listOf(MORNING, NIGHT)
            has("hs|at bedtime|bedtime|sone se pehle") || line.contains("سونے سے پہلے") -> listOf(LocalTime.of(22, 0))
            urdu.isNotEmpty() -> urdu
            has("od|once( a day)?|daily|1 time( a day)?|ek bar") || line.contains("روزانہ") -> listOf(MORNING)
            else -> emptyList()
        }
    }

    fun instructionsFor(line: String): String {
        fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(line)
        return when {
            has("after (meal|food|breakfast|lunch|dinner)|\\bp\\.?c\\.?\\b|khane ke baad") || line.contains("کھانے کے بعد") -> "After food"
            has("before (meal|food|breakfast|lunch|dinner)|empty stomach|\\ba\\.?c\\.?\\b|khane se pehle|nehar mun") || line.contains("کھانے سے پہلے") || line.contains("نہار منہ") -> "Before food"
            has("with (meal|food)") -> "With food"
            else -> ""
        }
    }

    private fun daysFor(line: String): Int? =
        Regex("(?:x|for|×)\\s*(\\d{1,3})\\s*(days?|d\\b)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("(\\d{1,3})\\s*(دن|din)").find(line)?.groupValues?.get(1)?.toIntOrNull()

    fun medicineFrom(line: String): RxMedicine? {
        val f = form.find(line)
        val dose = doseRe.find(line)
        if (f == null && dose == null) return null
        val rest = if (f != null) line.substring(f.range.last + 1) else line
        val stop = listOfNotNull(
            dose?.range?.first?.minus(f?.let { it.range.last + 1 } ?: 0),
            pattern.find(rest)?.range?.first,
            Regex("(?<![\\p{L}])(od|bd|tds|tid|bid|qid|hs|x|for|after|before|with|daily)(?![\\p{L}])|[-–(]|[\\u0600-\\u06FF]", RegexOption.IGNORE_CASE).find(rest)?.range?.first,
        ).filter { it > 0 }.minOrNull() ?: rest.length
        val name = rest.take(stop).trim().trimEnd('.', ',', '-', ':').trim()
        if (name.length < 2 || name.none { it.isLetter() }) return null
        val formName = f?.groupValues?.get(1)?.let { normalizeForm(it) } ?: ""
        return RxMedicine(
            name = name.split(Regex("\\s+")).joinToString(" ") { w -> if (w.all { it.isUpperCase() || !it.isLetter() } && w.length > 3) w.lowercase().replaceFirstChar { it.uppercase() } else w },
            dose = dose?.value?.replace(" ", "")?.lowercase() ?: "",
            form = formName,
            times = timesFor(line),
            instructions = instructionsFor(line),
            days = daysFor(line),
        )
    }

    private fun normalizeForm(f: String) = when (f.lowercase()) {
        "tab", "tabs", "tablet" -> "Tablet"
        "cap", "caps", "capsule" -> "Capsule"
        "syp", "syrup", "susp", "suspension" -> "Syrup"
        "inj", "injection" -> "Injection"
        "drop", "drops" -> "Drops"
        "inh", "inhaler" -> "Inhaler"
        "sachet" -> "Sachet"
        else -> "Cream"
    }

    fun prescription(text: String): Extracted.Prescription {
        val ls = lines(text)
        val doctor = ls.firstNotNullOfOrNull { l ->
            Regex("(?<![\\p{L}])(dr\\.?|doctor)\\s+([\\p{L}. ]{2,40})", RegexOption.IGNORE_CASE).find(l)?.let { m ->
                "Dr. " + m.groupValues[2].split(Regex(",|\\s(mbbs|fcps|mrcp|frcs|md)\\b", RegexOption.IGNORE_CASE))[0].trim().trimEnd('.')
            }
        }
        // A medicine's timing is sometimes on the line below it ("1+0+1 after meal").
        val meds = mutableListOf<RxMedicine>()
        ls.forEach { l ->
            val m = medicineFrom(l)
            if (m != null && (form.containsMatchIn(l) || m.dose.isNotEmpty())) meds += m
            else if (meds.isNotEmpty() && (timesFor(l).isNotEmpty() || instructionsFor(l).isNotEmpty())) {
                val last = meds.removeAt(meds.lastIndex)
                meds += last.copy(
                    times = last.times.ifEmpty { timesFor(l) },
                    instructions = last.instructions.ifEmpty { instructionsFor(l) },
                    days = last.days ?: daysFor(l),
                )
            }
        }
        return Extracted.Prescription(doctor, meds)
    }

    // ---- Reports ----

    private val labs = listOf("Chughtai", "Excel Labs", "Shaukat Khanum", "Aga Khan", "IDC", "Dr. Essa", "Citi Lab", "Islamabad Diagnostic", "Hormone Lab")
    private val tests = listOf(
        "Complete Blood Count" to "CBC", "CBC" to "CBC", "HbA1c" to "HbA1c", "Lipid Profile" to "Lipid profile", "Liver Function" to "LFT",
        "LFT" to "LFT", "Renal Function" to "RFT", "RFT" to "RFT", "Thyroid" to "Thyroid profile", "TSH" to "Thyroid profile",
        "Urine" to "Urine test", "Blood Sugar" to "Blood sugar", "Glucose" to "Blood sugar", "Ultrasound" to "Ultrasound", "X-Ray" to "X-ray", "XRay" to "X-ray",
        "Vitamin D" to "Vitamin D", "Dengue" to "Dengue test", "Typhoid" to "Typhoid test", "Widal" to "Typhoid test", "Hepatitis" to "Hepatitis test",
    )

    fun report(text: String): Extracted.Report {
        val ls = lines(text)
        val lab = labs.firstOrNull { text.contains(it, ignoreCase = true) }?.let { n -> ls.first { it.contains(n, ignoreCase = true) }.take(40) }
        val title = tests.filter { (k, _) -> Regex("(?<![A-Za-z])${Regex.escape(k)}(?![A-Za-z])", RegexOption.IGNORE_CASE).containsMatchIn(text) }
            .map { it.second }.distinct().take(3).joinToString(", ").ifEmpty { null }
        val date = valueAfter(ls, Regex("report(ed)?\\s*(on|date)|collect(ed|ion)\\s*(on|date)?|sample\\s*date|date", RegexOption.IGNORE_CASE)) { ScanDates.first(it)?.toString() }
            ?.let(LocalDate::parse) ?: ScanDates.first(text)
        return Extracted.Report(lab, title, date)
    }

    // ---- Documents ----

    fun document(text: String, today: LocalDate): Extracted.Document {
        val ls = lines(text)
        fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(text)
        val kind = when {
            has("passport") || text.contains("پاسپورٹ") -> "Passport"
            has("driving\\s*licen[cs]e|licen[cs]e\\s*no") || text.contains("لائسنس") -> "Driving licence"
            has("registration|token\\s*tax|chassis") || text.contains("رجسٹریشن") -> "Vehicle registration"
            has("insurance|policy") || text.contains("بیمہ") -> "Insurance"
            has("cnic|identity\\s*card|nadra|\\d{5}-\\d{7}-\\d") || text.contains("شناختی کارڈ") -> "CNIC"
            else -> null
        }
        val number = when (kind) {
            "CNIC" -> Regex("\\d{5}-\\d{7}-\\d").find(text)?.value
            "Passport" -> Regex("(?<![A-Z0-9])[A-Z]{2}\\d{7}(?![A-Z0-9])").find(text)?.value
            "Vehicle registration" -> valueAfter(ls, Regex("registration\\s*(no|number)\\.?|reg\\.?\\s*no\\.?", RegexOption.IGNORE_CASE)) {
                Regex("[A-Z]{2,4}[-\\s]?\\d{2}[-\\s]?\\d{1,4}|[A-Z]{2,4}[-\\s]?\\d{1,4}").find(it.trim(':', ' ').uppercase())?.value
            }
            else -> valueAfter(ls, Regex("(policy|licen[cs]e|document)\\s*(no|number|#)\\.?", RegexOption.IGNORE_CASE)) {
                Regex("[A-Z0-9][A-Z0-9/-]{4,}").find(it.trim(':', ' ').uppercase())?.value
            } ?: Regex("\\d{5}-\\d{7}-\\d").find(text)?.value
        }
        val name = valueAfter(ls, Regex("^(name|holder|owner|insured)\\b\\s*:?", RegexOption.IGNORE_CASE)) { s ->
            s.trim(':', ' ').takeIf { v -> v.length in 3..40 && v.count { it.isLetter() } >= 3 && v.none { it.isDigit() } }
        }
        val expiryLabel = Regex("expir(y|es|y date)|date\\s*of\\s*expiry|valid\\s*(till|until|upto|up to|thru)|paid\\s*(upto|up to|till)|token\\s*tax|renewal\\s*date|end\\s*date", RegexOption.IGNORE_CASE)
        val expiry = valueAfter(ls, expiryLabel) { ScanDates.first(it)?.toString() }?.let(LocalDate::parse)
            ?: ScanDates.all(text).filter { it.isAfter(today) }.maxOrNull()
        val issued = valueAfter(ls, Regex("date\\s*of\\s*issue|issue(d)?\\s*(on|date)?", RegexOption.IGNORE_CASE)) { ScanDates.first(it)?.toString() }?.let(LocalDate::parse)
        return Extracted.Document(kind, number, name, issued, expiry)
    }
}
