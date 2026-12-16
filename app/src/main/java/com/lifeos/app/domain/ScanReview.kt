package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalTime

/** A medicine as the user edits it; [times] is text like "08:00, 20:00". */
data class MedDraft(val name: String, val dose: String, val times: String, val instructions: String, val include: Boolean = true)

/** Editable text for every field of a scan. Nothing here is saved until the user confirms. */
sealed interface ReviewDraft {
    data class Bill(val company: String, val reference: String, val amount: String, val dueDate: String, val afterDue: String) : ReviewDraft
    data class Prescription(val doctor: String, val medicines: List<MedDraft>, val checked: Boolean = false, val keepPhoto: Boolean = true) : ReviewDraft
    data class Report(val title: String, val date: String) : ReviewDraft
    data class Document(val kind: String, val number: String, val name: String, val expiry: String) : ReviewDraft
}

enum class ReviewProblem { AmountBad, DateBad, TitleMissing, NoMedicines, MedicineName, MedicineTimes, NotChecked, NoMember }

object ScanReview {
    fun draft(e: Extracted): ReviewDraft = when (e) {
        is Extracted.Bill -> ReviewDraft.Bill(
            listOfNotNull(e.kind, e.company).joinToString(" · "), e.reference.orEmpty(), e.amount?.toString().orEmpty(),
            e.dueDate?.let(ScanDates::format).orEmpty(), e.amountAfterDue?.toString().orEmpty(),
        )
        is Extracted.Prescription -> ReviewDraft.Prescription(
            e.doctor.orEmpty(),
            e.medicines.map { m ->
                MedDraft(m.name, m.dose, m.times.joinToString(", ") { "%02d:%02d".format(it.hour, it.minute) }, listOfNotNull(m.instructions.ifEmpty { null }, m.days?.let { "$it days" }).joinToString(", "))
            },
        )
        is Extracted.Report -> ReviewDraft.Report(e.title.orEmpty(), e.date?.let(ScanDates::format).orEmpty())
        is Extracted.Document -> ReviewDraft.Document(e.kind.orEmpty(), e.number.orEmpty(), e.name.orEmpty(), e.expiry?.let(ScanDates::format).orEmpty())
    }

    /** "Rs 7,450/-" -> 7450. Blank gives null; anything unreadable gives -1. */
    fun parseAmount(text: String): Long? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val digits = t.replace(Regex("(?i)rs\\.?|pkr|/-|,|\\s"), "").substringBefore('.')
        return digits.toLongOrNull()?.takeIf { it in 0..99_999_999 } ?: -1
    }

    /** Any date form the scanner understands. Blank gives null; unreadable gives [LocalDate.MIN]. */
    fun parseDate(text: String): LocalDate? = if (text.isBlank()) null else ScanDates.first(text.trim()) ?: LocalDate.MIN

    fun times(text: String): List<LocalTime>? {
        val parts = text.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        return parts.map { MedicineForm.parseTime(it) ?: return null }.distinct().sorted()
    }

    /** Problems that stop saving. [memberChosen] matters only for health pages. */
    fun check(d: ReviewDraft, memberChosen: Boolean): List<ReviewProblem> = buildList {
        when (d) {
            is ReviewDraft.Bill -> {
                if (parseAmount(d.amount) == -1L || parseAmount(d.afterDue) == -1L) add(ReviewProblem.AmountBad)
                if (parseDate(d.dueDate) == LocalDate.MIN) add(ReviewProblem.DateBad)
            }
            is ReviewDraft.Prescription -> {
                val chosen = d.medicines.filter { it.include }
                if (chosen.isEmpty()) add(ReviewProblem.NoMedicines)
                if (chosen.any { it.name.isBlank() }) add(ReviewProblem.MedicineName)
                if (chosen.any { times(it.times) == null }) add(ReviewProblem.MedicineTimes)
                if (!d.checked) add(ReviewProblem.NotChecked)
                if (!memberChosen) add(ReviewProblem.NoMember)
            }
            is ReviewDraft.Report -> {
                if (d.title.isBlank()) add(ReviewProblem.TitleMissing)
                if (parseDate(d.date) == LocalDate.MIN) add(ReviewProblem.DateBad)
                if (!memberChosen) add(ReviewProblem.NoMember)
            }
            is ReviewDraft.Document -> {
                if (d.kind.isBlank()) add(ReviewProblem.TitleMissing)
                if (parseDate(d.expiry) == LocalDate.MIN) add(ReviewProblem.DateBad)
            }
        }
    }

    /** True when this type can be saved in this version (bills and documents arrive with Things). */
    fun canSave(d: ReviewDraft) = d is ReviewDraft.Prescription || d is ReviewDraft.Report
}
