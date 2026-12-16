package com.lifeos.app.data.report

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.reminders.at
import com.lifeos.app.domain.HealthReport
import com.lifeos.app.domain.RecordKind
import com.lifeos.app.domain.ReportAppointment
import com.lifeos.app.domain.ReportInput
import com.lifeos.app.domain.ReportSection
import com.lifeos.app.domain.SugarTiming
import com.lifeos.app.domain.VitalPoint
import com.lifeos.app.domain.VitalType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Makes a member's medical history as a PDF in the app's cache (`cache/exports`), entirely on
 * the phone, and hands it to the share sheet. Old exports are removed each time, so a shared
 * history does not stay behind in storage.
 */
class HistoryExport(
    private val context: Context,
    private val db: LifeOsDatabase,
    /** Draws the pages; tests swap it because Robolectric has no PDF engine. */
    private val renderer: (String, List<ReportSection>, File) -> Unit = ::render,
) {

    suspend fun input(memberId: Long): ReportInput? = withContext(Dispatchers.IO) {
        val m = db.familyDao().get(memberId) ?: return@withContext null
        val zone = ZoneId.systemDefault()
        fun time(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        ReportInput(
            name = m.name, relation = m.relation, birthDate = m.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            bloodGroup = m.bloodGroup, allergies = m.allergies, conditions = m.conditions, emergencyPhone = m.emergencyPhone,
            medicines = db.medicineDao().observeForMember(m.id).first().map { listOf(it.name, it.dose, it.times, it.instructions) },
            stoppedMedicines = db.medicineDao().observeStoppedForMember(m.id).first().map { "${it.name} ${it.dose}".trim() },
            vitals = db.vitalDao().observeForMember(m.id).first().mapNotNull { v ->
                val type = VitalType.fromName(v.type) ?: return@mapNotNull null
                val note = listOfNotNull(SugarTiming.fromName(v.timing)?.let(::timingText), v.note.ifBlank { null }).joinToString(", ").ifEmpty { null }
                Triple(type, VitalPoint(time(v.takenAtMillis), v.value, v.value2), note)
            },
            appointments = db.appointmentDao().observeForMember(m.id).first().map { ReportAppointment(it.title, it.place, it.at(), it.done) },
            vaccines = db.vaccineDao().observeForMember(m.id).first().map { it.code to it.givenDate },
            records = db.recordDao().observeForMember(m.id).first().map { r ->
                Triple(r.title, RecordKind.entries.firstOrNull { it.name == r.kind }?.let(::kindText) ?: r.kind, r.date)
            },
        )
    }

    /** Writes the PDF and returns its file, or null when the member no longer exists. */
    suspend fun write(memberId: Long, now: LocalDateTime = LocalDateTime.now()): File? {
        val data = input(memberId) ?: return null
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, HealthReport.fileName(data.name, now))
            renderer(HealthReport.header(data.name, now), HealthReport.build(data, now), file)
            file
        }
    }

    fun shareIntent(file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    companion object {
        // A4 in PDF points.
        private const val W = 595
        private const val H = 842
        private const val MARGIN = 44f
        private const val LABEL_W = 150f

        /** Draws the sections onto as many A4 pages as needed, wrapping long values. */
        fun render(header: String, sections: List<ReportSection>, out: File) {
            val doc = PdfDocument()
            val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
            val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; color = Color.rgb(20, 60, 120) }
            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.rgb(90, 90, 90) }
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.BLACK }
            val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = Color.rgb(110, 110, 110) }
            val rule = Paint().apply { color = Color.rgb(200, 200, 200); strokeWidth = 0.7f }

            var pageNo = 0
            var page: PdfDocument.Page? = null
            var y = 0f
            fun finish() {
                page?.let { p ->
                    p.canvas.drawText(HealthReport.FOOTER, MARGIN, H - 26f, small)
                    p.canvas.drawText("Page $pageNo", W - MARGIN - small.measureText("Page $pageNo"), H - 14f, small)
                    doc.finishPage(p)
                }
            }
            fun newPage() {
                finish()
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
                y = MARGIN + 6f
                wrap(header, title, W - 2 * MARGIN).forEach { line -> page!!.canvas.drawText(line, MARGIN, y, title); y += 19f }
                page!!.canvas.drawLine(MARGIN, y - 8f, W - MARGIN, y - 8f, rule)
                y += 6f
            }
            fun room(need: Float) { if (page == null || y + need > H - 44f) newPage() }

            sections.forEach { s ->
                room(40f)
                page!!.canvas.drawText(s.title, MARGIN, y, heading)
                y += 17f
                s.rows.forEach { (l, v) ->
                    val valueX = if (l.isEmpty()) MARGIN else MARGIN + LABEL_W
                    val lines = wrap(v, body, W - MARGIN - valueX)
                    val labelLines = if (l.isEmpty()) emptyList() else wrap(l, label, LABEL_W - 8f)
                    val count = maxOf(lines.size, labelLines.size, 1)
                    room(count * 13f + 3f)
                    labelLines.forEachIndexed { i, t -> page!!.canvas.drawText(t, MARGIN, y + i * 13f, label) }
                    lines.forEachIndexed { i, t -> page!!.canvas.drawText(t, valueX, y + i * 13f, body) }
                    y += count * 13f + 3f
                }
                y += 10f
            }
            if (page == null) newPage()
            finish()
            out.outputStream().use { doc.writeTo(it) }
            doc.close()
        }

        /** Splits [text] into lines that fit [width], breaking at spaces where possible. */
        fun wrap(text: String, paint: Paint, width: Float): List<String> {
            val out = mutableListOf<String>()
            text.split('\n').forEach { para ->
                var rest = para.trim()
                if (rest.isEmpty()) { out += ""; return@forEach }
                while (rest.isNotEmpty()) {
                    var n = paint.breakText(rest, true, width, null).coerceAtLeast(1)
                    if (n < rest.length) {
                        val space = rest.lastIndexOf(' ', n)
                        if (space > 0) n = space
                    }
                    out += rest.substring(0, n).trimEnd()
                    rest = rest.substring(n).trimStart()
                }
            }
            return out
        }

        private fun timingText(t: SugarTiming) = when (t) {
            SugarTiming.Fasting -> "fasting"
            SugarTiming.BeforeMeal -> "before meal"
            SugarTiming.AfterMeal -> "after meal"
            SugarTiming.Random -> "random"
        }

        private fun kindText(k: RecordKind) = when (k) {
            RecordKind.Prescription -> "prescription"
            RecordKind.Report -> "lab report"
            RecordKind.XRay -> "X-ray / scan"
            RecordKind.Other -> "other"
        }
    }
}
