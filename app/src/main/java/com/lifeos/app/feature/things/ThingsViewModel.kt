package com.lifeos.app.feature.things

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.AppContainer
import com.lifeos.app.data.db.Asset
import com.lifeos.app.data.db.ThingFile
import com.lifeos.app.data.records.FileTooLargeException
import com.lifeos.app.domain.AssetKind
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.Rupees
import com.lifeos.app.domain.ScanReview
import com.lifeos.app.domain.Things
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class ThingsTab { Assets, Bills, Documents, Notes }

data class AssetRow(val asset: Asset, val files: Int)

class ThingsViewModel(container: AppContainer) : ViewModel() {
    val tab = MutableStateFlow(ThingsTab.Assets)
    val assets: StateFlow<List<AssetRow>?> = combine(
        container.database.assetDao().observeAll(),
        container.database.thingFileDao().observeCounts(OWNER_ASSET),
    ) { list, counts ->
        val n = counts.associate { it.ownerId to it.n }
        list.map { AssetRow(it, n[it.id] ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** For the worth card: unpaid bills and documents expiring within a month (or expired). */
    val dueCounts: StateFlow<Pair<Int, Int>> = combine(
        container.database.billDao().observeUnpaid(),
        container.database.documentDao().observeAll(),
    ) { bills, docs ->
        val today = java.time.LocalDate.now()
        bills.size to docs.count { com.lifeos.app.domain.Documents.status(it.expiryDate?.let(java.time.LocalDate::parse), today).let { s -> s == com.lifeos.app.domain.DocStatus.Urgent || s == com.lifeos.app.domain.DocStatus.Expired } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0 to 0)
}

const val OWNER_ASSET = "asset"

/**
 * Photos and PDFs attached to an asset, bill or document ([owner] + [ownerId]), stored encrypted
 * like medical records.
 */
class Attachments(private val container: AppContainer, private val owner: String, private val ownerId: Long, private val scope: CoroutineScope) {
    private val files = container.database.thingFileDao()
    val list: StateFlow<List<ThingFile>> = files.observeFor(owner, ownerId).stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val problem = MutableStateFlow<Int?>(null)
    val busy = MutableStateFlow(false)

    fun attach(context: Context, uri: Uri?) {
        uri ?: return
        attach(context, com.lifeos.app.core.ui.AddFiles.describe(context, uri, fallbackMime = null))
    }

    fun attach(context: Context, f: com.lifeos.app.core.ui.AddedFile) {
        val uri = f.uri
        val mime = f.mime
        if (!MedicalRecords.isSupported(mime)) { problem.value = com.lifeos.app.R.string.err_unsupported_file; return }
        val display = f.name
        busy.value = true; problem.value = null
        scope.launch {
            try {
                val name = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { container.recordFiles.save(it, mime!!) } ?: error("unreadable")
                }
                files.insert(ThingFile(ownerType = owner, ownerId = ownerId, title = MedicalRecords.suggestTitle(display), fileName = name, mimeType = mime!!, addedAtMillis = System.currentTimeMillis()))
            } catch (_: FileTooLargeException) {
                problem.value = com.lifeos.app.R.string.err_file_too_large
            } catch (_: Exception) {
                problem.value = com.lifeos.app.R.string.err_unsupported_file
            } finally { busy.value = false; com.lifeos.app.core.ui.AddFiles.discard(context, uri) }
        }
    }

    /** Removes the attached files (rows and stored files), then runs [removeOwner]. */
    fun deleteAll(removeOwner: suspend () -> Unit) = scope.launch {
        val list = files.filesFor(owner, ownerId)
        files.deleteFor(owner, ownerId)
        removeOwner()
        withContext(Dispatchers.IO) { list.forEach { container.recordFiles.delete(it.fileName) } }
    }
}

/** One asset: its details and attached photos/documents. */
class AssetViewModel(private val container: AppContainer, private val assetId: Long) : ViewModel() {
    val asset: StateFlow<Asset?> = container.database.assetDao().observe(assetId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val files = Attachments(container, OWNER_ASSET, assetId, viewModelScope)

    fun delete(onDone: () -> Unit) = files.deleteAll { container.database.assetDao().delete(assetId); onDone() }
}

/** Adds ([assetId] 0) or edits an asset. Fields are text; [save] checks them first. */
class AssetEditViewModel(private val container: AppContainer, private val assetId: Long) : ViewModel() {
    val loaded = MutableStateFlow<Asset?>(null)
    val problem = MutableStateFlow<Things.AssetProblem?>(null)

    init {
        if (assetId != 0L) viewModelScope.launch { loaded.value = container.database.assetDao().get(assetId) }
    }

    fun save(kind: AssetKind, title: String, detail: String, value: String, purchase: String, warranty: String, note: String, onDone: (Long) -> Unit) {
        Things.checkAsset(title, value, purchase, warranty)?.let { problem.value = it; return }
        problem.value = null
        fun date(t: String) = ScanReview.parseDate(t)?.toString()
        viewModelScope.launch {
            val base = loaded.value ?: Asset(kind = kind.name, title = "", addedAtMillis = System.currentTimeMillis())
            val a = base.copy(
                kind = kind.name, title = title.trim(), detail = detail.trim(), value = Rupees.parse(value),
                purchaseDate = date(purchase), warrantyUntil = date(warranty), note = note.trim(),
            )
            val id = if (assetId == 0L) container.database.assetDao().insert(a) else { container.database.assetDao().update(a); assetId }
            onDone(id)
        }
    }
}

fun Asset.warrantyDate(): LocalDate? = warrantyUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
