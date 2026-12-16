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
    /** The flattened page, saved in the cache; [text] is null while it is being read. */
    data class Page(val page: Bitmap, val text: ScanText? = null, val type: DocType? = null) : ScanStep {
        /** The fields for the chosen type, pulled from the text. */
        val fields: Extracted? get() = if (text == null || type == null) null else ScanFields.extract(type, text.text)
    }
}

class ScanViewModel(private val app: Application) : AndroidViewModel(app) {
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
            if ((_step.value as? ScanStep.Page)?.page === page) _step.value = ScanStep.Page(page, text, DocTypes.guess(text.text).type)
        }
    }

    /** The user's choice always wins over the guess. */
    fun pickType(type: DocType) {
        val page = _step.value as? ScanStep.Page ?: return
        _step.value = page.copy(type = type)
    }

    fun retake() { _step.value = ScanStep.Camera }

    /** For screenshots and tests: start from a given step. */
    fun show(step: ScanStep) { _step.value = step }
}
