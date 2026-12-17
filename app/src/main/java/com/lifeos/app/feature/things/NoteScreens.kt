package com.lifeos.app.feature.things

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.FieldText
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.data.chat.ChatMedia
import com.lifeos.app.data.chat.VoiceRecorder
import com.lifeos.app.data.db.Note
import com.lifeos.app.data.db.NoteItem
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.NoteKind
import com.lifeos.app.domain.Notes
import com.lifeos.app.domain.TodoLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A note with its list items, for the Notes tab. */
data class NoteRow(val note: Note, val items: List<NoteItem>)

class NotesViewModel(container: AppContainer) : ViewModel() {
    private val dao = container.database.noteDao()
    val query = MutableStateFlow("")
    val rows: StateFlow<List<NoteRow>?> = combine(dao.observeAll(), dao.observeAllItems(), query) { notes, items, q ->
        val byNote = items.groupBy { it.noteId }
        notes.map { NoteRow(it, byNote[it.id].orEmpty()) }
            .filter { r -> Notes.matches(q, r.note.title, r.note.body, r.items.map { it.text }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** The Notes tab inside My things: notes, to-do lists and voice notes. */
@Composable
fun NotesTab(container: AppContainer, onOpen: (Long, NoteKind) -> Unit) {
    val vm: NotesViewModel = viewModel { NotesViewModel(container) }
    val rows by vm.rows.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(NoteKind.Text to R.string.note_new_text, NoteKind.List to R.string.note_new_list, NoteKind.Voice to R.string.note_new_voice).forEach { (k, label) ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(p.accent.copy(alpha = 0.16f)).border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .clickable { onOpen(0, k) }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(label), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
    }
    val list = rows
    if ((list?.size ?: 0) > 4 || q.isNotEmpty()) {
        BasicTextField(
            q, { vm.query.value = it }, singleLine = true, textStyle = FieldText.copy(fontSize = 14.sp), cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x0FFFFFFF)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(14.dp)).padding(12.dp),
            decorationBox = { inner -> if (q.isEmpty()) Text(stringResource(R.string.note_search), color = LifeColors.TextFaint, fontSize = 14.sp); inner() },
        )
    }
    if (list != null && list.isEmpty()) {
        GlassCard { Text(stringResource(if (q.isEmpty()) R.string.notes_empty else R.string.notes_none_found), color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }
    }
    list.orEmpty().forEach { r -> NoteCard(r) { onOpen(r.note.id, NoteKind.fromName(r.note.kind)) } }
}

@Composable
private fun NoteCard(r: NoteRow, onClick: () -> Unit) {
    val p = LocalProfession.current
    val kind = NoteKind.fromName(r.note.kind)
    GlassCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (kind) { NoteKind.Text -> "✎"; NoteKind.List -> "☑"; NoteKind.Voice -> "🎙" },
                color = p.accent, fontSize = 16.sp, modifier = Modifier.width(26.dp),
            )
            val title = Notes.title(r.note.title, r.note.body).ifEmpty {
                stringResource(when (kind) { NoteKind.Voice -> R.string.note_voice; NoteKind.List -> R.string.note_list; NoteKind.Text -> R.string.note_text })
            }
            Text(title, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (r.note.pinned) Text("📌", fontSize = 12.sp)
        }
        val detail = when (kind) {
            NoteKind.Text -> r.note.body.lines().map { it.trim() }.filter { it.isNotEmpty() }.drop(if (r.note.title.isBlank()) 1 else 0).take(2).joinToString(" · ")
            NoteKind.List -> {
                val (done, total) = Notes.progress(r.items.map { it.done })
                val open = r.items.filter { !it.done }.take(3).joinToString(", ") { it.text }
                stringResource(R.string.note_progress, done, total) + if (open.isNotEmpty()) " · $open" else ""
            }
            NoteKind.Voice -> ChatText.duration(r.note.durationMs ?: 0)
        }
        if (detail.isNotEmpty()) Text(detail, color = LifeColors.TextMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 26.dp, top = 2.dp))
        Text(com.lifeos.app.feature.chat.whenLabel(ChatText.label(r.note.updatedAtMillis, System.currentTimeMillis())), color = LifeColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(start = 26.dp, top = 4.dp))
    }
}

/** One editable to-do line; [key] keeps rows stable while editing. */
class EditLine(val key: Long, text: String, done: Boolean) {
    var text by mutableStateOf(text)
    var done by mutableStateOf(done)
}

class NoteViewModel(private val container: AppContainer, val noteId: Long) : ViewModel() {
    private val store = container.notes
    val note: StateFlow<Note?> = container.database.noteDao().observe(noteId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val lines = mutableStateListOf<EditLine>()
    private var nextKey = 1L
    var loaded by mutableStateOf(noteId == 0L)
        private set
    val playing = MutableStateFlow(false)
    private var player: MediaPlayer? = null

    init {
        if (noteId != 0L) viewModelScope.launch {
            container.database.noteDao().items(noteId).forEach { lines += EditLine(nextKey++, it.text, it.done) }
            loaded = true
        }
    }

    fun addLines(text: String) { Notes.linesToItems(text).forEach { lines += EditLine(nextKey++, it.text, it.done) } }

    /** Saves (and for a new note, creates) it; nothing is kept for an empty new note. */
    fun save(kind: NoteKind, title: String, body: String, then: () -> Unit) = viewModelScope.launch {
        when (kind) {
            NoteKind.Text -> store.saveText(noteId, title, body)
            NoteKind.List -> store.saveList(noteId, title, lines.map { TodoLine(it.text, it.done) })
            NoteKind.Voice -> if (noteId != 0L && note.value?.title != title.trim()) store.rename(noteId, title)
        }
        then()
    }

    fun saveVoice(bytes: ByteArray, durationMs: Long, title: String, then: (Long) -> Unit) = viewModelScope.launch { then(store.saveVoice(bytes, durationMs, title)) }

    fun setPinned(pinned: Boolean) = viewModelScope.launch { store.setPinned(noteId, pinned) }

    fun delete(then: () -> Unit) = viewModelScope.launch { stop(); store.delete(noteId); then() }

    fun togglePlay(context: Context) = viewModelScope.launch {
        if (playing.value) { stop(); return@launch }
        val n = note.value ?: return@launch
        val bytes = store.voice(n) ?: return@launch
        val file = withContext(Dispatchers.IO) { ChatMedia.playable(context, bytes) }
        try {
            player = MediaPlayer().apply { setDataSource(file.absolutePath); setOnCompletionListener { stop() }; prepare(); start() }
            playing.value = true
        } catch (_: Exception) { stop() }
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        playing.value = false
    }

    override fun onCleared() = stop()
}

/** Writing or changing one note, list or voice note. Leaving the screen saves it. */
@Composable
fun NoteScreen(container: AppContainer, noteId: Long, kind: NoteKind, onBack: () -> Unit, onCreated: (Long) -> Unit = {}) {
    val vm: NoteViewModel = viewModel(key = "note-$noteId") { NoteViewModel(container, noteId) }
    val note by vm.note.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var newItem by rememberSaveable { mutableStateOf("") }
    var filled by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(note) { note?.let { if (!filled) { title = it.title; body = it.body; filled = true } } }
    val leave = {
        if (newItem.isNotBlank()) { vm.addLines(newItem); newItem = "" }
        vm.save(kind, title, body, onBack)
    }
    BackHandler(onBack = { leave() })

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header(
            stringResource(when (kind) { NoteKind.Text -> R.string.note_text; NoteKind.List -> R.string.note_list; NoteKind.Voice -> R.string.note_voice }),
            onBack = { leave() },
            action = if (noteId != 0L) stringResource(if (note?.pinned == true) R.string.note_unpin else R.string.note_pin) else null,
            actionColor = p.accent,
            onAction = { vm.setPinned(note?.pinned != true) },
        )
        BasicTextField(
            title, { title = it.take(200) }, singleLine = true, textStyle = FieldText.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner -> if (title.isEmpty()) Text(stringResource(R.string.note_title_hint), color = LifeColors.TextFaint, fontSize = 20.sp, fontWeight = FontWeight.Bold); inner() },
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (kind) {
                NoteKind.Text -> BasicTextField(
                    body, { body = it.take(Notes.MAX_TEXT) }, textStyle = FieldText.copy(fontSize = 16.sp, lineHeight = 24.sp), cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                    decorationBox = { inner -> if (body.isEmpty()) Text(stringResource(R.string.note_body_hint), color = LifeColors.TextFaint, fontSize = 16.sp); inner() },
                )
                NoteKind.List -> {
                    vm.lines.forEach { line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (line.done) p.accent else Color.Transparent)
                                    .border(1.5.dp, if (line.done) p.accent else LifeColors.TextMuted, RoundedCornerShape(7.dp)).clickable { line.done = !line.done },
                                contentAlignment = Alignment.Center,
                            ) { if (line.done) Text("✓", color = Color(0xFF071018), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.width(12.dp))
                            BasicTextField(
                                line.text, { line.text = it.replace("\n", " ").take(500) }, textStyle = FieldText.copy(
                                    fontSize = 15.sp, color = if (line.done) LifeColors.TextMuted else LifeColors.Text,
                                    textDecoration = if (line.done) TextDecoration.LineThrough else TextDecoration.None,
                                ),
                                cursorBrush = SolidColor(p.accent), modifier = Modifier.weight(1f),
                            )
                            Text("✕", color = LifeColors.TextFaint, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { vm.lines.remove(line) }.padding(8.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("+", color = p.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                        BasicTextField(
                            newItem, { v -> if ('\n' in v) { vm.addLines(v); newItem = "" } else newItem = v }, singleLine = false,
                            textStyle = FieldText.copy(fontSize = 15.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { vm.addLines(newItem); newItem = "" }),
                            decorationBox = { inner -> if (newItem.isEmpty()) Text(stringResource(R.string.note_add_item), color = LifeColors.TextFaint, fontSize = 15.sp); inner() },
                        )
                    }
                }
                NoteKind.Voice -> if (noteId == 0L) VoiceRecorderCard(vm, title) { id -> onCreated(id) } else VoicePlayer(vm, note)
            }
        }
        if (noteId != 0L) {
            Text(
                stringResource(R.string.note_delete), color = LifeColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }.padding(vertical = 8.dp),
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.note_delete_q)) },
            confirmButton = { TextButton({ confirmDelete = false; vm.delete(onBack) }) { Text(stringResource(R.string.note_delete), color = LifeColors.Danger) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun VoicePlayer(vm: NoteViewModel, note: Note?) {
    val p = LocalProfession.current
    val context = LocalContext.current
    val playing by vm.playing.collectAsStateWithLifecycle()
    GlassCard(strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, p.accent2))).clickable { vm.togglePlay(context) },
                contentAlignment = Alignment.Center,
            ) { Text(if (playing) "❚❚" else "▶", color = Color(0xFF071018), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(16.dp))
            Text(ChatText.duration(note?.durationMs ?: 0), color = LifeColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun VoiceRecorderCard(vm: NoteViewModel, title: String, onSaved: (Long) -> Unit) {
    val p = LocalProfession.current
    val context = LocalContext.current
    val recorder = remember { VoiceRecorder(context, MAX_VOICE_MS) }
    var since by remember { mutableStateOf<Long?>(null) }
    var ms by remember { mutableStateOf(0L) }
    var problem by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }
    val finish = {
        since = null
        recorder.stop()?.let { m -> vm.saveVoice(m.bytes, m.durationMs, title, onSaved) }
    }
    LaunchedEffect(since) {
        val s = since ?: return@LaunchedEffect
        while (true) {
            ms = System.currentTimeMillis() - s
            if (ms >= MAX_VOICE_MS) { finish(); break }
            delay(250)
        }
    }
    val start = { if (runCatching { recorder.start() }.isSuccess) { ms = 0; since = System.currentTimeMillis(); problem = null } else problem = R.string.chat_file_error }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) start() else problem = R.string.chat_mic_denied }
    GlassCard(strong = true) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (since != null) ChatText.duration(ms) else stringResource(R.string.note_tap_to_record), color = LifeColors.Text, fontSize = if (since != null) 28.sp else 15.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(if (since != null) LifeColors.Danger else p.accent).clickable {
                    if (since != null) finish()
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                    else ask.launch(Manifest.permission.RECORD_AUDIO)
                },
                contentAlignment = Alignment.Center,
            ) { Text(if (since != null) "■" else "●", color = Color(0xFF071018), fontSize = 30.sp) }
            Text(stringResource(R.string.note_voice_limit, (MAX_VOICE_MS / 60_000).toInt()), color = LifeColors.TextMuted, fontSize = 12.sp)
            problem?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 13.sp) }
        }
    }
}

const val MAX_VOICE_MS = 15 * 60_000L
