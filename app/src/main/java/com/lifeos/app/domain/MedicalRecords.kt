package com.lifeos.app.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

/** What a saved medical file is. Stored by name, so new kinds can be added later. */
enum class RecordKind {
    Prescription, Report, XRay, Other;

    companion object {
        fun fromName(name: String?): RecordKind = entries.firstOrNull { it.name == name } ?: Other
    }
}

enum class RecordProblem { TitleMissing, BadDate, FutureDate, Unsupported, TooLarge }

/** Rules for medical record files (photos and PDFs), kept free of Android for tests. */
object MedicalRecords {
    /** Larger files are refused; a phone photo of a report is usually 2–6 MB. */
    const val MAX_BYTES = 20L * 1024 * 1024

    val PICKER_TYPES = arrayOf("image/*", "application/pdf")

    fun isPdf(mime: String): Boolean = mime == "application/pdf"

    fun isSupported(mime: String?): Boolean = mime != null && (isPdf(mime) || mime.startsWith("image/"))

    fun extensionFor(mime: String): String = when (mime) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/heic", "image/heif" -> "heic"
        else -> "bin"
    }

    /** "lab_report-2026-12.pdf" becomes "lab report 2026 12": a starting title the user can change. */
    fun suggestTitle(displayName: String?): String =
        (displayName ?: "").substringBeforeLast('.').replace(Regex("[_\\-]+"), " ").replace(Regex("\\s+"), " ").trim().take(60)

    /** Parses "2026-12-16". Records cannot be dated in the future. */
    fun parseDate(text: String, today: LocalDate): Pair<LocalDate?, RecordProblem?> {
        val date = try { LocalDate.parse(text.trim()) } catch (_: DateTimeParseException) { return null to RecordProblem.BadDate }
        return if (date.isAfter(today)) null to RecordProblem.FutureDate else date to null
    }

    fun check(title: String, date: String, today: LocalDate): RecordProblem? =
        if (title.isBlank()) RecordProblem.TitleMissing else parseDate(date, today).second

    /** Newest month first, newest record first within a month. */
    fun <T> groupByMonth(items: List<T>, date: (T) -> LocalDate): List<Pair<YearMonth, List<T>>> =
        items.sortedByDescending(date).groupBy { YearMonth.from(date(it)) }.toList().sortedByDescending { it.first }
}
