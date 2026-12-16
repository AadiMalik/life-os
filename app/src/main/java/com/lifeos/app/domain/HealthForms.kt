package com.lifeos.app.domain

import java.time.LocalTime

/** Checks for the medicine and family member forms. The screens map each problem to a message. */
enum class FormProblem { NameMissing, NoTimes, BadTime, BadBloodGroup, BadPhone, BadBirthDate }

object MedicineForm {
    /** Times come as "08:00, 20:00". Every part must be a real time, so a typo is not silently dropped. */
    fun check(name: String, times: String): FormProblem? {
        if (name.isBlank()) return FormProblem.NameMissing
        val parts = times.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return FormProblem.NoTimes
        if (parts.any { parseTime(it) == null }) return FormProblem.BadTime
        return null
    }

    /** Accepts "8:00", "08:00", "20.30" and "8"; returns null for anything else. */
    fun parseTime(text: String): LocalTime? {
        val m = Regex("""^(\d{1,2})(?:[:.](\d{2}))?$""").matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        return if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
    }

    /** Stored form: "08:00,20:00", sorted, no repeats. Call only after [check] passed. */
    fun normalizeTimes(times: String): String =
        times.split(',').mapNotNull { parseTime(it) }.distinct().sorted().joinToString(",")
}

object MemberForm {
    val BLOOD_GROUPS = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")

    /** "b+ve", "O negative", "ab +" become "B+", "O-", "AB+". Blank gives "", anything else null. */
    fun normalizeBloodGroup(text: String): String? {
        val t = text.trim().uppercase().replace(" ", "")
        if (t.isEmpty()) return ""
        val m = Regex("""^(AB|A|B|O)(\+|-|\+VE|-VE|POS|NEG|POSITIVE|NEGATIVE)$""").matchEntire(t) ?: return null
        val sign = if (m.groupValues[2].startsWith("+") || m.groupValues[2].startsWith("POS")) "+" else "-"
        return m.groupValues[1] + sign
    }

    /** Keeps a leading + and the digits. Blank gives "", fewer than 7 or more than 15 digits gives null. */
    fun normalizePhone(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return ""
        if (!t.all { it.isDigit() || it in "+-() " }) return null
        val digits = t.filter(Char::isDigit)
        if (digits.length !in 7..15) return null
        return (if (t.startsWith("+")) "+" else "") + digits
    }

    /** Blank gives "", a real past date gives it as ISO text, anything else null. */
    fun normalizeBirthDate(text: String, today: java.time.LocalDate = java.time.LocalDate.now()): String? {
        val t = text.trim()
        if (t.isEmpty()) return ""
        val d = try { java.time.LocalDate.parse(t) } catch (_: java.time.format.DateTimeParseException) { return null }
        return if (d.isAfter(today) || d.isBefore(today.minusYears(130))) null else d.toString()
    }

    fun check(name: String, bloodGroup: String, phone: String, birthDate: String = ""): FormProblem? = when {
        name.isBlank() -> FormProblem.NameMissing
        normalizeBloodGroup(bloodGroup) == null -> FormProblem.BadBloodGroup
        normalizePhone(phone) == null -> FormProblem.BadPhone
        normalizeBirthDate(birthDate) == null -> FormProblem.BadBirthDate
        else -> null
    }
}
