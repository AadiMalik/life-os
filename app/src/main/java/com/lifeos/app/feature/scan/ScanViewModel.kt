package com.lifeos.app.feature.scan

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.data.scan.PageImage
import com.lifeos.app.data.scan.TextReader
import com.lifeos.app.domain.ScanText
import com.lifeos.app.domain.DocType
import com.lifeos.app.domain.DocTypes
import com.lifeos.app.domain.Extracted
import com.lifeos.app.domain.ScanFields
import com.lifeos.app.domain.ScanReview
import com.lifeos.app.domain.ReviewDraft
import com.lifeos.app.domain.RecordKind
import com.lifeos.app.domain.MedicineForm
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.db.Medicine
import com.lifeos.app.data.db.Bill
import com.lifeos.app.data.db.ThingFile
import com.lifeos.app.data.db.SavedDocument
import androidx.room.withTransaction
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import com.lifeos.app.domain.DocumentEdges
import com.lifeos.app.domain.Pt
import com.lifeos.app.domain.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ScanStep {
    data object Camera : ScanStep
    data object Working : ScanStep
    /** The photo with the page corners the user can drag. [found] is false when the default frame is shown. */
    data class Crop(val photo: Bitmap, val quad: Quad, val found: Boolean) : ScanStep
    /** Every field editable; [memberId] is who a health page belongs to. */
    data class Review(val page: Bitmap, val type: DocType, val draft: ReviewDraft, val memberId: Long?, val saving: Boolean = false) : ScanStep {
        val problems get() = ScanReview.check(draft, memberId != null)
    }

    /** Saved: [medicines] added and whether the photo went into the medical record. */
    data class Saved(val type: DocType, val medicines: Int, val photo: Boolean, val billId: Long? = null, val docId: Long? = null, val note: com.lifeos.app.domain.NoteTarget? = null) : ScanStep

    /** The flattened page, saved in the cache; [text] is null while it is being read. */
    data class Page(val page: Bitmap, val text: ScanText? = null, val type: DocType? = null) : ScanStep {
        /** The fields for the chosen type, pulled from the text. */
        val fields: Extracted? get() = if (text == null || type == null) null else ScanFields.extract(type, text.text)
    }
}

class ScanViewModel(private val app: Application, private val container: AppContainer) : AndroidViewModel(app) {
    val members: StateFlow<List<FamilyMember>> = container.database.familyDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var lastText: ScanText? = null
    private var lastFields: com.lifeos.app.domain.Extracted? = null

    /** Built on first use so opening the camera does not load the reading models. */
    var reader: TextReader? = null
    private fun reader() = reader ?: TextReader(urdu = com.lifeos.app.data.scan.TesseractUrdu(app)).also { reader = it }

    private val _step = MutableStateFlow<ScanStep>(ScanStep.Camera)
    val step: StateFlow<ScanStep> = _step
    private val _error = MutableStateFlow(false)
    /** The last photo could not be read (broken file, out of memory). */
    val error: StateFlow<Boolean> = _error

    fun onCaptured(raw: Bitmap, rotation: Int) = process { PageImage.upright(raw, rotation) }

    fun onPicked(uri: Uri) = process { PageImage.load(app, uri) }

    private fun process(load: () -> Bitmap?) {
        _step.value = ScanStep.Working
        _error.value = false
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { load()?.let { bmp -> val (q, found) = PageImage.findPage(bmp); ScanStep.Crop(bmp, q, found) } }.getOrNull()
            }
            if (result == null) { _error.value = true; _step.value = ScanStep.Camera } else _step.value = result
        }
    }

    fun moveCorner(index: Int, to: Pt) {
        val crop = _step.value as? ScanStep.Crop ?: return
        val p = DocumentEdges.clamp(to, crop.photo.width.toFloat(), crop.photo.height.toFloat())
        _step.value = crop.copy(quad = crop.quad.with(index, p))
    }

    /** Uses the whole photo instead of the frame. */
    fun useWholePhoto() {
        val crop = _step.value as? ScanStep.Crop ?: return
        val w = crop.photo.width.toFloat(); val h = crop.photo.height.toFloat()
        _step.value = crop.copy(quad = Quad(Pt(0f, 0f), Pt(w, 0f), Pt(w, h), Pt(0f, h)))
    }

    /** Set when the scan was opened for one kind of page (e.g. "Scan a prescription" in Health). */
    var preferredType: DocType? = null

    fun confirmCrop() {
        val crop = _step.value as? ScanStep.Crop ?: return
        if (!DocumentEdges.isConvex(crop.quad)) return
        _step.value = ScanStep.Working
        viewModelScope.launch {
            val page = withContext(Dispatchers.Default) {
                runCatching { PageImage.flatten(crop.photo, crop.quad).also { PageImage.save(it, PageImage.pageFile(app)) } }.getOrNull()
            }
            if (page == null) { _step.value = crop; _error.value = true; return@launch }
            _step.value = ScanStep.Page(page)
            val text = withContext(Dispatchers.Default) { reader().read(page) }
            lastText = text
            if ((_step.value as? ScanStep.Page)?.page === page) _step.value = ScanStep.Page(page, text, preferredType ?: DocTypes.guess(text.text).type)
        }
    }

    /** The user's choice always wins over the guess. */
    fun pickType(type: DocType) {
        val page = _step.value as? ScanStep.Page ?: return
        _step.value = page.copy(type = type)
    }

    /** Opens the review with what was found; the user edits and confirms there. */
    fun review() {
        val page = _step.value as? ScanStep.Page ?: return
        val type = page.type ?: return
        val fields = page.fields ?: return
        lastFields = fields
        _step.value = ScanStep.Review(page.page, type, ScanReview.draft(fields), members.value.singleOrNull()?.id ?: members.value.firstOrNull { it.isSelf }?.id)
    }

    fun edit(draft: ReviewDraft) { (_step.value as? ScanStep.Review)?.let { _step.value = it.copy(draft = draft) } }

    fun pickMember(id: Long) { (_step.value as? ScanStep.Review)?.let { _step.value = it.copy(memberId = id) } }

    fun backToPage() {
        val r = _step.value as? ScanStep.Review ?: return
        _step.value = ScanStep.Page(r.page, lastText, r.type)
    }

    /** Saves only after every check passed; called from the "Confirm & save" button. */
    fun save() {
        val r = _step.value as? ScanStep.Review ?: return
        if (r.saving || r.problems.isNotEmpty()) return
        val memberId = r.memberId ?: if (r.draft is ReviewDraft.Bill || r.draft is ReviewDraft.Document || r.draft is ReviewDraft.Note) 0L else return
        _step.value = r.copy(saving = true)
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { store(r, memberId) } }.getOrNull()
            _step.value = result ?: r.also { _error.value = true }
        }
    }

    /**
     * Saves one medicine of the prescription now (the user tapped "Save this medicine" after
     * checking it). The others stay on the form to check and save later or all together.
     */
    fun saveOne(index: Int) {
        val r = _step.value as? ScanStep.Review ?: return
        val d = r.draft as? ReviewDraft.Prescription ?: return
        val memberId = r.memberId ?: return
        val m = d.medicines.getOrNull(index)?.takeIf(ScanReview::canSaveOne) ?: return
        viewModelScope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    container.database.medicineDao().insert(
                        Medicine(memberId = memberId, name = m.name.trim(), dose = m.dose.trim(), instructions = m.instructions.trim(), times = MedicineForm.normalizeTimes(m.times.replace('،', ','))),
                    )
                }
            }.isSuccess
            if (!ok) { _error.value = true; return@launch }
            val now = _step.value as? ScanStep.Review ?: return@launch
            val nd = now.draft as? ReviewDraft.Prescription ?: return@launch
            _step.value = now.copy(draft = nd.copy(medicines = nd.medicines.toMutableList().also { it[index] = it[index].copy(saved = true) }))
        }
    }

    private suspend fun store(r: ScanStep.Review, memberId: Long): ScanStep.Saved {
        val month = (lastFields as? com.lifeos.app.domain.Extracted.Bill)?.month
        val db = container.database
        val today = LocalDate.now()
        suspend fun photo(kind: RecordKind, title: String, date: LocalDate) {
            val bytes = ByteArrayOutputStream().also { r.page.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
            val name = container.recordFiles.save(ByteArrayInputStream(bytes), "image/jpeg")
            db.recordDao().insert(MedicalRecord(memberId = memberId, title = title, kind = kind.name, date = date.toString(), fileName = name, mimeType = "image/jpeg", addedAtMillis = System.currentTimeMillis()))
        }
        return when (val d = r.draft) {
            is ReviewDraft.Prescription -> {
                val chosen = d.medicines.filter { it.include && !it.saved }
                db.withTransaction {
                    chosen.forEach { m ->
                        db.medicineDao().insert(
                            Medicine(memberId = memberId, name = m.name.trim(), dose = m.dose.trim(), instructions = m.instructions.trim(), times = MedicineForm.normalizeTimes(m.times.replace('،', ','))),
                        )
                    }
                }
                if (d.keepPhoto) photo(RecordKind.Prescription, listOf("Prescription", d.doctor.trim()).filter { it.isNotEmpty() }.joinToString(" · "), today)
                ScanStep.Saved(r.type, chosen.size + d.medicines.count { it.saved }, d.keepPhoto)
            }
            is ReviewDraft.Note -> {
                val items = ScanReview.noteItems(d)
                val title = d.title.trim()
                when (d.target) {
                    com.lifeos.app.domain.NoteTarget.List ->
                        container.notes.saveList(0, title, items.map { com.lifeos.app.domain.TodoLine(it) })
                    com.lifeos.app.domain.NoteTarget.Note -> container.notes.saveText(0, title, d.text.trim())
                    com.lifeos.app.domain.NoteTarget.Tasks -> db.withTransaction {
                        items.forEach { t ->
                            db.toolDao().insert(com.lifeos.app.data.db.ToolEntry(tool = com.lifeos.app.domain.ToolKind.Tasks.name, title = t.take(200), group = title, createdAtMillis = System.currentTimeMillis()))
                        }
                    }
                }
                ScanStep.Saved(r.type, items.size, false, note = d.target)
            }
            is ReviewDraft.Report -> {
                val date = ScanReview.parseDate(d.date)?.takeIf { it != LocalDate.MIN && !it.isAfter(today) } ?: today
                photo(RecordKind.Report, d.title.trim(), date)
                ScanStep.Saved(r.type, 0, true)
            }
            is ReviewDraft.Bill -> {
                val bytes = ByteArrayOutputStream().also { r.page.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                val name = container.recordFiles.save(ByteArrayInputStream(bytes), "image/jpeg")
                val billId = db.withTransaction {
                    val id = db.billDao().insert(
                        Bill(
                            kind = d.kind.name, title = d.company.trim(), reference = d.reference.trim(),
                            amount = ScanReview.parseAmount(d.amount), amountAfterDue = ScanReview.parseAmount(d.afterDue),
                            dueDate = ScanReview.parseDate(d.dueDate)!!.toString(), month = month?.toString(), repeatMonthly = d.repeat,
                            addedAtMillis = System.currentTimeMillis(),
                        ),
                    )
                    db.thingFileDao().insert(ThingFile(ownerType = "bill", ownerId = id, title = "Bill photo", fileName = name, mimeType = "image/jpeg", addedAtMillis = System.currentTimeMillis()))
                    id
                }
                ScanStep.Saved(r.type, 0, true, billId)
            }
            is ReviewDraft.Document -> {
                val bytes = ByteArrayOutputStream().also { r.page.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                val name = container.recordFiles.save(ByteArrayInputStream(bytes), "image/jpeg")
                val docId = db.withTransaction {
                    val id = db.documentDao().insert(
                        SavedDocument(
                            kind = d.kind.name, title = d.title.trim(), number = d.number.trim(), holder = d.name.trim(),
                            issuedDate = ScanReview.parseDate(d.issued)?.toString(), expiryDate = ScanReview.parseDate(d.expiry)?.toString(),
                            addedAtMillis = System.currentTimeMillis(),
                        ),
                    )
                    db.thingFileDao().insert(ThingFile(ownerType = "document", ownerId = id, title = "Document photo", fileName = name, mimeType = "image/jpeg", addedAtMillis = System.currentTimeMillis()))
                    id
                }
                ScanStep.Saved(r.type, 0, true, docId = docId)
            }
        }
    }

    fun retake() { _step.value = ScanStep.Camera }

    /** For screenshots and tests: start from a given step. */
    fun show(step: ScanStep) { _step.value = step }
}
