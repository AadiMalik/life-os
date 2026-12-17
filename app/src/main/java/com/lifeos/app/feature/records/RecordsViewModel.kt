package com.lifeos.app.feature.records

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.FamilyMember
import com.lifeos.app.data.db.MedicalRecord
import com.lifeos.app.data.records.FileTooLargeException
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.RecordKind
import com.lifeos.app.domain.RecordProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** A file the user picked, waiting for a title, kind and date before it is saved. */
data class PickedFile(val uri: Uri, val mime: String, val suggestedTitle: String)

class RecordsViewModel(private val container: AppContainer, private val memberId: Long) : ViewModel() {
    private val dao = container.database.recordDao()

    val member: StateFlow<FamilyMember?> = container.database.familyDao().observeAll()
        .map { list -> list.firstOrNull { it.id == memberId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val records: StateFlow<List<MedicalRecord>?> = dao.observeForMember(memberId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val picked = MutableStateFlow<PickedFile?>(null)
    val problem = MutableStateFlow<RecordProblem?>(null)
    val busy = MutableStateFlow(false)

    fun onPicked(context: Context, uri: Uri?) {
        if (uri == null) return
        onAdded(com.lifeos.app.core.ui.AddFiles.describe(context, uri, fallbackMime = null))
    }

    /** A photo taken, or a photo / PDF chosen: asks for its title and kind next. */
    fun onAdded(f: com.lifeos.app.core.ui.AddedFile) {
        if (!MedicalRecords.isSupported(f.mime)) { problem.value = RecordProblem.Unsupported; return }
        problem.value = null
        picked.value = PickedFile(f.uri, f.mime!!, MedicalRecords.suggestTitle(f.name))
    }

    fun cancelPick() { picked.value = null; problem.value = null }

    /** Copies the picked file in (encrypted when the database is) and saves the record. */
    fun save(context: Context, title: String, kind: RecordKind, date: String) {
        val file = picked.value ?: return
        val today = LocalDate.now()
        MedicalRecords.check(title, date, today)?.let { problem.value = it; return }
        val day = MedicalRecords.parseDate(date, today).first!!
        busy.value = true
        viewModelScope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(file.uri) ?: error("Cannot read the file")
                    input.use { container.recordFiles.save(it, file.mime) }
                }
                dao.insert(
                    MedicalRecord(
                        memberId = memberId, title = title.trim(), kind = kind.name, date = day.toString(),
                        fileName = name, mimeType = file.mime, addedAtMillis = System.currentTimeMillis(),
                    ),
                )
                picked.value = null; problem.value = null
                com.lifeos.app.core.ui.AddFiles.discard(context, file.uri)
            } catch (_: FileTooLargeException) {
                problem.value = RecordProblem.TooLarge
            } catch (_: Exception) {
                problem.value = RecordProblem.Unsupported
            } finally {
                busy.value = false
            }
        }
    }
}

sealed interface RecordContent {
    data object Loading : RecordContent
    data class Image(val bitmap: ImageBitmap) : RecordContent
    data class Pdf(val pages: Int) : RecordContent
    data object Failed : RecordContent
}

/** Opens one medical record. */
class RecordViewerViewModel(private val container: AppContainer, private val recordId: Long, cacheDir: File) :
    FileViewerViewModel(container, cacheDir, "record-$recordId", {
        container.database.recordDao().get(recordId)?.let { it.fileName to it.mimeType }
    }) {
    val record: StateFlow<MedicalRecord?> = container.database.recordDao().observe(recordId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        val rec = record.value ?: container.database.recordDao().get(recordId) ?: return@launch
        container.database.recordDao().delete(rec.id)
        withContext(Dispatchers.IO) { container.recordFiles.delete(rec.fileName) }
        onDone()
    }
}

/**
 * Shows one stored file (photo or PDF) from the encrypted store. PDFs are drawn page by page as
 * they scroll into view, so big files stay light. [source] gives the stored name and type.
 */
open class FileViewerViewModel(
    private val container: AppContainer,
    private val cacheDir: File,
    private val tag: String,
    private val source: suspend () -> Pair<String, String>?,
) : ViewModel() {
    val content = MutableStateFlow<RecordContent>(RecordContent.Loading)

    private var pdf: PdfRenderer? = null
    private var pdfFd: ParcelFileDescriptor? = null
    private var tempFile: File? = null
    private val pdfLock = Mutex()

    init {
        viewModelScope.launch {
            content.value = withContext(Dispatchers.IO) {
                runCatching {
                    val (name, mime) = source() ?: return@runCatching RecordContent.Failed
                    val bytes = container.recordFiles.read(name)
                    if (MedicalRecords.isPdf(mime)) openPdf(bytes) else decodeImage(bytes)
                }.getOrDefault(RecordContent.Failed)
            }
        }
    }

    private fun decodeImage(bytes: ByteArray): RecordContent {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE || bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return RecordContent.Failed
        return RecordContent.Image(bmp.asImageBitmap())
    }

    /** PdfRenderer needs a real file: the decrypted copy lives in the cache only while the viewer is open. */
    private fun openPdf(bytes: ByteArray): RecordContent {
        val tmp = File(cacheDir, "view-$tag.pdf").apply { writeBytes(bytes) }
        tempFile = tmp
        val fd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
        pdfFd = fd
        val renderer = PdfRenderer(fd)
        pdf = renderer
        return RecordContent.Pdf(renderer.pageCount)
    }

    suspend fun renderPage(index: Int, widthPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        pdfLock.withLock {
            val renderer = pdf ?: return@withLock null
            renderer.openPage(index).use { page ->
                val w = widthPx.coerceIn(400, 1600)
                val h = (w.toLong() * page.height / page.width).toInt()
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp.asImageBitmap()
            }
        }
    }

    override fun onCleared() {
        runCatching { pdf?.close() }
        runCatching { pdfFd?.close() }
        tempFile?.delete()
    }

    private companion object { const val MAX_SIDE = 2048 }
}
