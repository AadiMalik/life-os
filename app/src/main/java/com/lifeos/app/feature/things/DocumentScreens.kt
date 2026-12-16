package com.lifeos.app.feature.things

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.core.ui.SectionLabel
import com.lifeos.app.data.db.SavedDocument
import com.lifeos.app.data.reminders.expiry
import com.lifeos.app.domain.DocKind
import com.lifeos.app.domain.DocStatus
import com.lifeos.app.domain.Documents
import com.lifeos.app.domain.MedicalRecords
import com.lifeos.app.domain.ScanDates
import com.lifeos.app.domain.ScanReview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val OWNER_DOCUMENT = "document"

class DocumentsViewModel(container: AppContainer) : ViewModel() {
    val all: StateFlow<List<SavedDocument>?> = container.database.documentDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

class DocumentViewModel(private val container: AppContainer, private val docId: Long) : ViewModel() {
    val doc: StateFlow<SavedDocument?> = container.database.documentDao().observe(docId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val files = Attachments(container, OWNER_DOCUMENT, docId, viewModelScope)
    fun delete(onDone: () -> Unit) = files.deleteAll { container.database.documentDao().delete(docId); onDone() }
}

class DocumentEditViewModel(private val container: AppContainer, private val docId: Long) : ViewModel() {
    val loaded = MutableStateFlow<SavedDocument?>(null)
    val problem = MutableStateFlow<Documents.DocProblem?>(null)

    init { if (docId != 0L) viewModelScope.launch { loaded.value = container.database.documentDao().get(docId) } }

    fun save(kind: DocKind, title: String, number: String, holder: String, issued: String, expiry: String, remind: Int, note: String, onDone: (Long) -> Unit) {
        Documents.check(title, issued, expiry)?.let { problem.value = it; return }
        problem.value = null
        viewModelScope.launch {
            val base = loaded.value ?: SavedDocument(kind = kind.name, title = "", addedAtMillis = System.currentTimeMillis())
            val d = base.copy(
                kind = kind.name, title = title.trim(), number = number.trim(), holder = holder.trim(),
                issuedDate = ScanReview.parseDate(issued)?.toString(), expiryDate = ScanReview.parseDate(expiry)?.toString(),
                remindDaysBefore = remind, note = note.trim(),
            )
            val id = if (docId == 0L) container.database.documentDao().insert(d) else { container.database.documentDao().update(d); docId }
            onDone(id)
        }
    }
}

private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val red = Color(0xFFFCA5A5)
private val amber = Color(0xFFFCD34D)
private val green = Color(0xFF86EFAC)

@Composable
fun DocumentsTab(container: AppContainer, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val vm: DocumentsViewModel = viewModel { DocumentsViewModel(container) }
    val all by vm.all.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    val today = LocalDate.now()
    val list = all
    if (list != null && list.isEmpty()) {
        GlassCard { Text(stringResource(R.string.documents_empty), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
    }
    val urgent = Documents.mostUrgent(list.orEmpty().map { it.id to it.expiry() }, today)?.let { id -> list!!.first { it.id == id } }
    if (urgent != null) ExpiryBanner(urgent, today) { onOpen(urgent.id) }
    list.orEmpty().forEach { DocumentRow(it, today) { onOpen(it.id) } }
    Text(
        stringResource(R.string.add_document), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAdd).padding(vertical = 8.dp),
    )
}

/** The red card from the design for the document that expires soonest (or already has). */
@Composable
private fun ExpiryBanner(d: SavedDocument, today: LocalDate, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x1FF87171)).border(1.dp, Color(0x66F87171), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(expiryText(d.expiry()!!, today), color = red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(docTitle(d), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(
            stringResource(R.string.open), color = Color(0xFF1A0606), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFF87171)).clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun expiryText(expiry: LocalDate, today: LocalDate): String {
    val days = Documents.daysLeft(expiry, today)
    return when {
        days < 0 -> stringResource(R.string.doc_expired_on, ScanDates.format(expiry))
        days == 0L -> stringResource(R.string.doc_expires_today)
        else -> pluralStringResource(R.plurals.doc_expires_in, days.toInt(), days.toInt(), ScanDates.format(expiry))
    }
}

@Composable
fun DocumentRow(d: SavedDocument, today: LocalDate, onClick: () -> Unit) {
    val kind = DocKind.fromName(d.kind)
    val (bg, fg) = docTagColors(kind)
    val expiry = d.expiry()
    val status = Documents.status(expiry, today)
    val sub = listOfNotNull(
        d.holder.ifBlank { null },
        expiry?.let { if (status == DocStatus.Expired) stringResource(R.string.doc_expired_month, it.format(monthYear)) else stringResource(R.string.doc_expires_month, it.format(monthYear)) }
            ?: stringResource(R.string.doc_no_expiry),
    ).joinToString(" · ")
    val (right, rightColor) = when (status) {
        DocStatus.NoExpiry -> "" to LifeColors.TextMuted
        DocStatus.Valid -> stringResource(R.string.doc_valid) to green
        DocStatus.Soon -> Documents.monthsLeft(expiry!!, today).toInt().let { pluralStringResource(R.plurals.doc_months, it, it) } to amber
        DocStatus.Urgent -> Documents.daysLeft(expiry!!, today).toInt().let { pluralStringResource(R.plurals.doc_days, it, it) } to red
        DocStatus.Expired -> stringResource(R.string.doc_expired) to red
    }
    GlassCard(onClick = onClick, radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(52.dp).height(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                Text(kind.tag, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(docTitle(d), color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = LifeColors.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (right.isNotEmpty()) Text(right, color = rightColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun docTitle(d: SavedDocument): String = d.title.ifBlank { stringResource(docLabel(DocKind.fromName(d.kind))) }

fun docTagColors(kind: DocKind): Pair<Color, Color> = when (kind) {
    DocKind.Cnic -> Color(0x33818CF8) to Color(0xFFA5B4FC)
    DocKind.Passport -> Color(0x2E4ADE80) to Color(0xFF86EFAC)
    DocKind.Licence -> Color(0x2EFBBF24) to Color(0xFFFCD34D)
    DocKind.Insurance -> Color(0x33F87171) to Color(0xFFFCA5A5)
    DocKind.Registration -> Color(0x2E38BDF8) to Color(0xFF7DD3FC)
    DocKind.Other -> Color(0x2E94A3B8) to Color(0xFFCBD5E1)
}

fun docLabel(k: DocKind) = when (k) {
    DocKind.Cnic -> R.string.doc_cnic
    DocKind.Passport -> R.string.doc_passport
    DocKind.Licence -> R.string.doc_licence
    DocKind.Registration -> R.string.doc_registration
    DocKind.Insurance -> R.string.doc_insurance
    DocKind.Other -> R.string.kind_other
}

/** One document: number, holder, dates, expiry state, its photos, edit and delete. */
@Composable
fun DocumentScreen(container: AppContainer, docId: Long, onBack: () -> Unit, onEdit: () -> Unit, onOpenFile: (Long) -> Unit) {
    val vm: DocumentViewModel = viewModel(key = "doc-$docId") { DocumentViewModel(container, docId) }
    val doc by vm.doc.collectAsStateWithLifecycle()
    val files by vm.files.list.collectAsStateWithLifecycle()
    val problem by vm.files.problem.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = LocalProfession.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.files.attach(context, it) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val d = doc
        Header(d?.let { docTitle(it) } ?: "", onBack, stringResource(R.string.edit), p.accent, onEdit)
        if (d == null) return@Column
        val today = LocalDate.now()
        val expiry = d.expiry()
        val status = Documents.status(expiry, today)
        GlassCard(strong = true) {
            val kind = DocKind.fromName(d.kind)
            Text(stringResource(docLabel(kind)).uppercase(), color = docTagColors(kind).second, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            if (d.number.isNotBlank()) Text(d.number, color = LifeColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                if (expiry == null) stringResource(R.string.doc_no_expiry) else expiryText(expiry, today),
                color = when (status) { DocStatus.Expired, DocStatus.Urgent -> red; DocStatus.Soon -> amber; DocStatus.Valid -> green; else -> LifeColors.TextMuted },
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            listOf(
                R.string.sf_name to d.holder.ifBlank { null },
                R.string.doc_issued to d.issuedDate?.let { ScanDates.format(LocalDate.parse(it)) },
                R.string.sf_expiry to expiry?.let(ScanDates::format),
                R.string.remind_me to expiry?.let { stringResource(R.string.days_before, d.remindDaysBefore) },
                R.string.asset_note to d.note.ifBlank { null },
            ).filter { it.second != null }.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(stringResource(label), color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
                    Text(value!!, color = LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.55f))
                }
            }
            if (status == DocStatus.Expired || status == DocStatus.Urgent) {
                Text(stringResource(R.string.doc_renewed_hint), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        GlassCard {
            SectionLabel(stringResource(R.string.photos_documents))
            files.forEach { f ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenFile(f.id) }.padding(vertical = 8.dp)) {
                    Text(if (MedicalRecords.isPdf(f.mimeType)) "PDF" else "IMG", color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                    Text(f.title, color = LifeColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                stringResource(R.string.add_photo_document), color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { pick.launch(MedicalRecords.PICKER_TYPES) }.padding(vertical = 8.dp),
            )
            problem?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 13.sp) }
        }
        Text(
            stringResource(R.string.delete_document), color = LifeColors.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_document_q)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Add ([docId] 0) or edit a document; renewing one is editing its expiry date. */
@Composable
fun DocumentEditScreen(container: AppContainer, docId: Long, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val vm: DocumentEditViewModel = viewModel(key = "doc-edit-$docId") { DocumentEditViewModel(container, docId) }
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var kind by rememberSaveable { mutableStateOf(DocKind.Cnic) }
    val kindName = stringResource(docLabel(kind))
    var title by rememberSaveable { mutableStateOf("") }
    var number by rememberSaveable { mutableStateOf("") }
    var holder by rememberSaveable { mutableStateOf("") }
    var issued by rememberSaveable { mutableStateOf("") }
    var expiry by rememberSaveable { mutableStateOf("") }
    var remind by rememberSaveable { mutableIntStateOf(Documents.DEFAULT_REMIND) }
    var note by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(loaded) {
        loaded?.let { d ->
            kind = DocKind.fromName(d.kind); title = d.title; number = d.number; holder = d.holder
            issued = d.issuedDate?.let { ScanDates.format(LocalDate.parse(it)) }.orEmpty(); expiry = d.expiry()?.let(ScanDates::format).orEmpty()
            remind = d.remindDaysBefore; note = d.note
        }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(if (docId == 0L) R.string.add_document_title else R.string.edit_document), onBack)
        Chips(DocKind.entries, kind, { stringResource(docLabel(it)) }) { kind = it }
        val err = problem
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.doc_title_hint)) }, placeholder = { Text(kindName) }, singleLine = true, isError = err == Documents.DocProblem.NameMissing, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(number, { number = it }, label = { Text(stringResource(R.string.sf_number)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(holder, { holder = it }, label = { Text(stringResource(R.string.doc_holder_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(issued, { issued = it }, label = { Text(stringResource(R.string.doc_issued)) }, singleLine = true, isError = err == Documents.DocProblem.BadDate, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(expiry, { expiry = it }, label = { Text(stringResource(R.string.doc_expiry_hint)) }, singleLine = true, isError = err != null && err != Documents.DocProblem.NameMissing, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.remind_me), color = LifeColors.TextMuted, fontSize = 12.sp)
        Chips(Documents.REMIND_OPTIONS, remind, { stringResource(R.string.days_before, it) }) { remind = it }
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.asset_note)) }, modifier = Modifier.fillMaxWidth())
        err?.let {
            Text(
                stringResource(when (it) { Documents.DocProblem.NameMissing -> R.string.err_name; Documents.DocProblem.BadDate -> R.string.err_date; Documents.DocProblem.ExpiryBeforeIssue -> R.string.doc_err_order }),
                color = LifeColors.Danger, fontSize = 13.sp,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { vm.save(kind, title.ifBlank { kindName }, number, holder, issued, expiry, remind, note, onSaved) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.save), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}
