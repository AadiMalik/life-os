package com.lifeos.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One block of the PDF: a heading and label/value rows (label may be empty for plain lines). */
data class ReportSection(val title: String, val rows: List<Pair<String, String>>)

/** Plain inputs for the report, so it can be built and tested without the database. */
data class ReportInput(
    val name: String,
    val relation: String,
    val birthDate: LocalDate?,
    val bloodGroup: String?,
    val allergies: String?,
    val conditions: String?,
    val emergencyPhone: String?,
    /** name, dose, times ("08:00,20:00"), instructions */
    val medicines: List<List<String>>,
    val stoppedMedicines: List<String>,
    /** type, value, value2, takenAt */
    val vitals: List<Triple<VitalType, VitalPoint, String?>>,
    /** title, place, at, done */
    val appointments: List<ReportAppointment>,
    val vaccines: List<Pair<String, String>>,
    /** title, kind, date */
    val records: List<Triple<String, String, String>>,
)

data class ReportAppointment(val title: String, val place: String, val at: LocalDateTime, val done: Boolean)

/**
 * The medical history a family member can hand to a doctor. English, plain and factual: it
 * lists what was recorded and never interprets it. Vitals show the last 90 days in summary and
 * the most recent readings in full.
 */
object HealthReport {
    private val day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val dayTime = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
    const val RECENT_READINGS = 12

    fun build(input: ReportInput, now: LocalDateTime): List<ReportSection> = buildList {
        add(
            ReportSection(
                "Patient",
                listOfNotNull(
                    "Name" to input.name,
                    input.relation.takeIf { it.isNotBlank() }?.let { "Relation" to it },
                    input.birthDate?.let { "Date of birth" to "${it.format(day)} (age ${ageText(it, now.toLocalDate())})" },
                    "Blood group" to (input.bloodGroup ?: "Not recorded"),
                    "Allergies" to (input.allergies ?: "None recorded"),
                    "Conditions" to (input.conditions ?: "None recorded"),
                    input.emergencyPhone?.let { "Emergency phone" to it },
                ),
            ),
        )
        add(
            ReportSection(
                "Current medicines",
                input.medicines.map { (name, dose, times, how) ->
                    val at = MedicineSchedule.parseTimes(times).joinToString(", ") { MedicineSchedule.format(it) }
                    "$name $dose".trim() to listOf(at, how).filter { it.isNotBlank() }.joinToString(" · ")
                }.ifEmpty { listOf("" to "None recorded") },
            ),
        )
        if (input.stoppedMedicines.isNotEmpty()) add(ReportSection("Stopped medicines", input.stoppedMedicines.map { "" to it }))

        VitalType.entries.forEach { type ->
            val all = input.vitals.filter { it.first == type }.sortedByDescending { it.second.at }
            if (all.isEmpty()) return@forEach
            val window = Vitals.window(all.map { it.second }, 90, now)
            val rows = mutableListOf<Pair<String, String>>()
            Vitals.summary(window)?.let { s ->
                rows += "Last 90 days" to "${s.count} readings · average ${Vitals.format(type, s.average, s.average2)} · " +
                    "lowest ${Vitals.format(type, s.lowest.value, s.lowest.value2)} · highest ${Vitals.format(type, s.highest.value, s.highest.value2)} ${type.unit}"
            }
            all.take(RECENT_READINGS).forEach { (_, p, note) ->
                rows += p.at.format(dayTime) to (Vitals.format(type, p.value, p.value2) + " " + type.unit + (note?.let { " ($it)" } ?: ""))
            }
            add(ReportSection(vitalTitle(type), rows))
        }

        if (input.appointments.isNotEmpty()) {
            add(
                ReportSection(
                    "Appointments",
                    input.appointments.sortedByDescending { it.at }.map { a ->
                        a.at.format(dayTime) to listOf(a.title, a.place, if (a.done) "done" else if (a.at.isAfter(now)) "upcoming" else "").filter { it.isNotBlank() }.joinToString(" · ")
                    },
                ),
            )
        }
        if (input.vaccines.isNotEmpty()) {
            add(ReportSection("Vaccinations given", input.vaccines.sortedBy { it.second }.map { (code, date) -> code to LocalDate.parse(date).format(day) }))
        }
        if (input.records.isNotEmpty()) {
            add(ReportSection("Saved records (files kept on the phone)", input.records.sortedByDescending { it.third }.map { (t, k, d) -> LocalDate.parse(d).format(day) to "$t · $k" }))
        }
    }

    fun header(name: String, now: LocalDateTime): String = "Medical history: $name — made with Life OS on ${now.format(dayTime)}"

    const val FOOTER = "Recorded by the patient or family in Life OS. Not a medical document; please confirm details with the patient."

    fun fileName(name: String, now: LocalDateTime): String =
        "Medical history - " + name.replace(Regex("[^\\p{L}\\p{N} ]"), "").trim().ifEmpty { "member" } + " - " + now.toLocalDate() + ".pdf"

    private fun vitalTitle(t: VitalType) = when (t) {
        VitalType.Sugar -> "Blood sugar"
        VitalType.BloodPressure -> "Blood pressure"
        VitalType.Weight -> "Weight"
        VitalType.Height -> "Height"
    }

    private fun ageText(birth: LocalDate, today: LocalDate): String {
        val (y, m, _) = EpiSchedule.age(birth, today)
        return if (y > 0) "$y y" else "$m m"
    }
}
