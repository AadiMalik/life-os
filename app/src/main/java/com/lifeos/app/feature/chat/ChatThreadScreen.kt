package com.lifeos.app.feature.chat

import androidx.compose.foundation.background
import com.lifeos.app.data.chat.OtherApps
import com.lifeos.app.domain.chat.ExternalApps
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.lifeos.app.data.chat.ChatLink
import com.lifeos.app.data.db.ChatContact
import com.lifeos.app.data.db.ChatMessage
import com.lifeos.app.domain.chat.ChatCircle
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.MessageStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import android.content.ActivityNotFoundException
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.lifeos.app.data.chat.ChatMedia
import com.lifeos.app.data.chat.MediaTooLargeException
import com.lifeos.app.data.chat.PreparedMedia
import com.lifeos.app.data.chat.VoiceRecorder
import com.lifeos.app.domain.chat.MediaType

class ChatThreadViewModel(private val container: AppContainer, private val peer: String) : ViewModel() {
    private val dao = container.database.chatDao()
    val link: StateFlow<ChatLink> = container.chat.state
    val contact: StateFlow<ChatContact?> = dao.observeContact(peer).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val groupId: String? = com.lifeos.app.data.chat.ChatEngine.groupId(peer)
    val group: StateFlow<com.lifeos.app.data.db.ChatGroup?> = (groupId?.let { dao.observeGroup(it) } ?: kotlinx.coroutines.flow.flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** Names for group senders. */
    val names: StateFlow<Map<String, String>> = dao.observeContacts().map { l -> l.associate { it.uid to it.name } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun leaveGroup() = viewModelScope.launch { groupId?.let { container.chatEngine.leaveGroup(it); container.chat.kick() } }
    /** Opening the thread (and every new message while it is open) marks it read. */
    val messages: StateFlow<List<ChatMessage>?> = dao.observeThread(peer)
        .onEach { list -> if (list.any { !it.fromMe && it.readAtMillis == null }) dao.markRead(peer, System.currentTimeMillis()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun send(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch { container.chatEngine.sendText(peer, text); container.chat.kick() }
    }

    fun retry(clientId: String) = viewModelScope.launch { container.chatEngine.retry(clientId); container.chat.kick() }

    fun setCircle(c: ChatCircle?) = viewModelScope.launch { dao.setCircle(peer, c?.name) }

    /** A short message under the composer (file too big, could not open...). */
    val notice = MutableStateFlow<Int?>(null)
    /** Received files being fetched right now. */
    val downloading = MutableStateFlow<Set<Long>>(emptySet())
    /** The voice note playing now. */
    val playing = MutableStateFlow<Long?>(null)
    private var player: MediaPlayer? = null

    fun sendPicked(context: Context, uri: Uri) = viewModelScope.launch {
        notice.value = null
        val prepared = try { withContext(Dispatchers.IO) { ChatMedia.prepare(context, uri) } }
            catch (_: MediaTooLargeException) { notice.value = R.string.chat_too_large; return@launch }
            catch (_: Exception) { notice.value = R.string.chat_file_error; return@launch }
        sendPrepared(prepared)
    }

    fun sendPrepared(m: PreparedMedia) = viewModelScope.launch {
        try {
            container.chatEngine.sendMedia(peer, m.type, m.bytes, m.mime, m.name, m.durationMs)
            container.chat.kick()
        } catch (_: Exception) { notice.value = R.string.chat_too_large }
    }

    fun download(id: Long) = viewModelScope.launch {
        downloading.value += id
        try { container.chatEngine.download(id) } finally { downloading.value -= id }
    }

    suspend fun bytes(m: ChatMessage): ByteArray? = container.chatEngine.fileBytes(m)

    fun open(context: Context, m: ChatMessage) = viewModelScope.launch {
        val b = bytes(m) ?: run { notice.value = R.string.chat_file_error; return@launch }
        val intent = withContext(Dispatchers.IO) { ChatMedia.viewIntent(context, b, m.fileName.orEmpty().ifBlank { "file" }, m.mime ?: "application/octet-stream") }
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { notice.value = R.string.chat_no_app }
    }

    fun togglePlay(context: Context, m: ChatMessage) = viewModelScope.launch {
        val wasThis = playing.value == m.id
        stopPlaying()
        if (wasThis) return@launch
        val b = bytes(m) ?: run { notice.value = R.string.chat_file_error; return@launch }
        val file = withContext(Dispatchers.IO) { ChatMedia.playable(context, b) }
        try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPlaying() }
                prepare(); start()
            }
            playing.value = m.id
        } catch (_: Exception) { stopPlaying(); notice.value = R.string.chat_file_error }
    }

    fun stopPlaying() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        playing.value = null
    }

    override fun onCleared() { stopPlaying() }
}

@Composable
fun ChatThreadScreen(container: AppContainer, peer: String, onBack: () -> Unit, preview: Boolean = false) {
    val vm: ChatThreadViewModel = viewModel(key = "thread-$peer") { ChatThreadViewModel(container, peer) }
    val realLink by vm.link.collectAsStateWithLifecycle()
    val link = if (preview) ChatLink.Online else realLink
    val contact by vm.contact.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    var draft by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val p = LocalProfession.current
    val group by vm.group.collectAsStateWithLifecycle()
    val names by vm.names.collectAsStateWithLifecycle()
    val isGroup = vm.groupId != null
    val name = if (isGroup) group?.name ?: "" else contact?.name ?: peer
    val list = messages ?: emptyList()
    val listState = rememberLazyListState()
    LaunchedEffect(list.size) { if (list.isNotEmpty()) listState.scrollToItem(list.size) }
    val context = LocalContext.current
    val notice by vm.notice.collectAsStateWithLifecycle()
    // While this chat is on screen its messages do not ring, and its notification goes away.
    androidx.compose.runtime.DisposableEffect(peer) {
        container.chatPresence.openThread = peer
        container.chatNotifier.cancel(peer)
        onDispose { if (container.chatPresence.openThread == peer) container.chatPresence.openThread = null }
    }
    var attach by remember { mutableStateOf(false) }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> vm.sendPicked(context, u) } }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> vm.sendPicked(context, u) } }
    val recorder = remember { VoiceRecorder(context) }
    var recordingSince by remember { mutableStateOf<Long?>(null) }
    var recordedMs by remember { mutableStateOf(0L) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { recorder.cancel(); vm.stopPlaying() } }
    LaunchedEffect(recordingSince) {
        val since = recordingSince ?: return@LaunchedEffect
        while (true) {
            recordedMs = System.currentTimeMillis() - since
            if (recordedMs >= VoiceRecorder.MAX_MS) { recordingSince = null; recorder.stop()?.let(vm::sendPrepared); break }
            delay(250)
        }
    }
    val startRecording = {
        if (runCatching { recorder.start() }.isSuccess) { recordedMs = 0; recordingSince = System.currentTimeMillis() } else vm.notice.value = R.string.chat_file_error
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) startRecording() else vm.notice.value = R.string.chat_mic_denied }

    val whatsApp = {
        val number = OtherApps.whatsAppNumber(context, contact?.email, contact?.name ?: "")
        if (number == null) vm.notice.value = R.string.chat_no_number
        else if (!OtherApps.open(context, ExternalApps.whatsAppLink(number))) vm.notice.value = R.string.chat_no_link_app
    }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) whatsApp() else vm.notice.value = R.string.chat_no_number }
    val openWhatsApp = {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) whatsApp()
        else askContacts.launch(android.Manifest.permission.READ_CONTACTS)
    }
    val openMeet = { if (!OtherApps.open(context, ExternalApps.MEET_NEW)) vm.notice.value = R.string.chat_no_link_app }
    var wantVideo by remember { mutableStateOf(false) }
    val callScope = rememberCoroutineScope()
    val dial = { video: Boolean ->
        when (link) {
            ChatLink.NotSetUp -> vm.notice.value = R.string.call_not_setup
            ChatLink.Online -> { callScope.launch { container.calls.dial(peer, video) }; Unit }
            else -> vm.notice.value = R.string.call_offline
        }
    }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[android.Manifest.permission.RECORD_AUDIO] == true) dial(wantVideo) else vm.notice.value = R.string.call_need_mic
    }
    val startCall = { video: Boolean ->
        wantVideo = video
        val need = if (video) arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA) else arrayOf(android.Manifest.permission.RECORD_AUDIO)
        if (need.all { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) dial(video) else askCall.launch(need)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = LifeColors.Text, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(horizontal = 10.dp))
            Avatar(peer, name, 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { menu = true }) {
                Text(name, color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinkBadge(link)
                    if (isGroup) group?.let { g -> Text("  ·  " + androidx.compose.ui.res.pluralStringResource(R.plurals.chat_members, g.memberList().size, g.memberList().size), color = LifeColors.TextMuted, fontSize = 11.sp) }
                    else ChatCircle.fromName(contact?.circle)?.let { Text("  ·  " + it.label(), color = LifeColors.TextMuted, fontSize = 11.sp) }
                }
                if (isGroup) DropdownMenu(menu, { menu = false }) {
                    group?.memberList()?.forEach { u -> Text(names[u] ?: u, color = LifeColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_open_meet)) }, onClick = { menu = false; openMeet() })
                    if (group?.left == false) DropdownMenuItem(text = { Text(stringResource(R.string.chat_leave_group), color = LifeColors.Danger) }, onClick = { menu = false; vm.leaveGroup() })
                } else DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_open_whatsapp)) }, onClick = { menu = false; openWhatsApp() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_open_meet)) }, onClick = { menu = false; openMeet() })
                    Text(stringResource(R.string.chat_circle), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    ChatCircle.entries.forEach { c -> DropdownMenuItem(text = { Text(c.label()) }, onClick = { menu = false; vm.setCircle(c) }) }
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_circle_none)) }, onClick = { menu = false; vm.setCircle(null) })
                }
            }
            if (!isGroup) {
                CallButton("📞", stringResource(R.string.call_voice)) { startCall(false) }
                CallButton("🎥", stringResource(R.string.call_video)) { startCall(true) }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Text(
                    "🔒 " + stringResource(R.string.chat_encrypted), color = LifeColors.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                )
                if (messages != null && list.isEmpty()) {
                    Text(stringResource(R.string.chat_say_hi), color = LifeColors.TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
                }
            }
            items(list, key = { it.id }) { m -> Bubble(m, name, online = link == ChatLink.Online, vm = vm, senderName = if (isGroup && !m.fromMe) m.sender?.let { names[it] ?: it } else null) { vm.retry(m.clientId) } }
        }
        notice?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp).clickable { vm.notice.value = null }) }
        if (group?.left == true) {
            Text(stringResource(R.string.chat_left_group), color = LifeColors.TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(20.dp))
            return@Column
        }
        if (recordingSince != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundButton("✕", false) { recordingSince = null; recorder.cancel() }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(LifeColors.Danger.copy(alpha = 0.14f)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(LifeColors.Danger))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.chat_recording, ChatText.duration(recordedMs)), color = LifeColors.Text, fontSize = 15.sp)
                }
                Spacer(Modifier.width(8.dp))
                RoundButton("➤", true) { recordingSince = null; recorder.stop()?.let(vm::sendPrepared) }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Bottom) {
            Box {
                RoundButton("+", false) { attach = true }
                DropdownMenu(attach, { attach = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_attach_photo)) }, onClick = { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_attach_video)) }, onClick = { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_attach_file)) }, onClick = { attach = false; pickFile.launch(arrayOf("*/*")) })
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(Color(0x14FFFFFF))
                    .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(23.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) Text(stringResource(R.string.chat_type), color = LifeColors.TextMuted, fontSize = 15.sp)
                BasicTextField(draft, { draft = it.take(com.lifeos.app.domain.chat.ChatPayload.MAX_TEXT) }, textStyle = TextStyle(color = LifeColors.Text, fontSize = 15.sp), cursorBrush = SolidColor(LifeColors.Text), maxLines = 5, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(8.dp))
            if (draft.isNotBlank()) RoundButton("➤", true) { vm.send(draft); draft = "" }
            else RoundButton("🎤", false) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                else askMic.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage, name: String, online: Boolean, vm: ChatThreadViewModel, senderName: String?, onRetry: () -> Unit) {
    val p = LocalProfession.current
    if (m.kind == "call") {
        val missed = !m.fromMe && com.lifeos.app.domain.chat.CallFlow.parseLog(m.text)?.why == com.lifeos.app.domain.chat.CallEnd.Missed
        Text(
            (if (missed) "☎ " else "📞 ") + com.lifeos.app.feature.call.callLogText(m.text) + "  ·  " + ChatText.time(m.atMillis),
            color = if (missed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        return
    }
    if (m.kind == "notice") {
        Text(
            noticeText(m.text, if (m.fromMe) null else senderName ?: name), color = Color(0xFFFCD34D), fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        return
    }
    val status = MessageStatus.entries.firstOrNull { it.name == m.status }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.fromMe) Alignment.End else Alignment.Start) {
        val shape = if (m.fromMe) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
        Column(
            Modifier.widthIn(max = 290.dp).clip(shape)
                .then(if (m.fromMe) Modifier.background(p.accent.copy(alpha = 0.22f)).border(1.dp, p.accent.copy(alpha = 0.35f), shape) else Modifier.background(Color(0x14FFFFFF)).border(1.dp, LifeColors.GlassBorder, shape))
                .then(if (status == MessageStatus.Failed) Modifier.clickable(onClick = onRetry) else Modifier)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            senderName?.let { Text(it, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 2.dp)) }
            if (m.kind == "undecryptable") Text(stringResource(R.string.chat_undecryptable), color = LifeColors.TextMuted, fontSize = 14.sp)
            else {
                if (m.mediaType != null) MediaContent(m, vm)
                if (m.text.isNotEmpty()) Text(m.text, color = LifeColors.Text, fontSize = 15.sp, lineHeight = 20.sp)
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(ChatText.time(m.atMillis), color = LifeColors.TextMuted, fontSize = 10.sp)
                if (m.fromMe) {
                    val tick = when (status) { MessageStatus.Sent -> "✓"; MessageStatus.Failed -> "!"; else -> "◷" }
                    Text(" $tick", color = if (status == MessageStatus.Failed) LifeColors.Danger else LifeColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        when (status) {
            MessageStatus.Queued, MessageStatus.Sending -> if (m.fromMe && !online) Text(stringResource(R.string.chat_waiting), color = LifeColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp, end = 4.dp))
            MessageStatus.Failed -> Text(stringResource(R.string.chat_failed), color = LifeColors.Danger, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp, end = 4.dp).clickable(onClick = onRetry))
            else -> {}
        }
    }
}

@Composable
private fun RoundButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val p = LocalProfession.current
    Box(
        Modifier.size(46.dp).clip(CircleShape)
            .then(if (filled) Modifier.background(Brush.linearGradient(listOf(p.accent, p.accent2))) else Modifier.background(Color(0x14FFFFFF)).border(1.dp, LifeColors.GlassBorder, CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (filled) Color(0xFF071018) else LifeColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

/** Photo, voice note, video or file inside a bubble. */
@Composable
private fun MediaContent(m: ChatMessage, vm: ChatThreadViewModel) {
    val context = LocalContext.current
    val p = LocalProfession.current
    val type = MediaType.fromName(m.mediaType) ?: MediaType.File
    val downloading by vm.downloading.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    if (m.localFile == null) {
        val label = when {
            m.mediaGone -> stringResource(R.string.chat_gone)
            m.id in downloading -> stringResource(R.string.chat_downloading)
            else -> stringResource(R.string.chat_download, ChatText.size(m.size ?: 0))
        }
        Column(Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = !m.mediaGone && m.id !in downloading) { vm.download(m.id) }.padding(vertical = 4.dp)) {
            Text(mediaTitle(type, m), color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(label, color = if (m.mediaGone) LifeColors.TextMuted else p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        return
    }
    when (type) {
        MediaType.Photo -> {
            val bmp by produceState<android.graphics.Bitmap?>(null, m.localFile) { value = withContext(Dispatchers.IO) { vm.bytes(m)?.let { ChatMedia.thumbnail(it) } } }
            val b = bmp
            if (b != null) {
                Image(
                    b.asImageBitmap(), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(bottom = 4.dp).width(240.dp).height((240f * b.height / b.width).coerceIn(120f, 320f).dp)
                        .clip(RoundedCornerShape(12.dp)).clickable { vm.open(context, m) },
                )
            } else Box(Modifier.padding(bottom = 4.dp).size(240.dp, 160.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF)))
        }
        MediaType.Voice -> Row(Modifier.padding(bottom = 2.dp).width(200.dp), verticalAlignment = Alignment.CenterVertically) {
            val on = playing == m.id
            Box(Modifier.size(38.dp).clip(CircleShape).background(p.accent).clickable { vm.togglePlay(context, m) }, contentAlignment = Alignment.Center) {
                Text(if (on) "❚❚" else "▶", color = Color(0xFF071018), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (on) p.accent else LifeColors.TextMuted.copy(alpha = 0.4f)))
            Spacer(Modifier.width(10.dp))
            Text(ChatText.duration(m.durationMs ?: 0), color = LifeColors.TextMuted, fontSize = 12.sp)
        }
        MediaType.Video, MediaType.File -> Row(
            Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).clickable { vm.open(context, m) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(p.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Text(if (type == MediaType.Video) "▶" else "📄", color = p.accent, fontSize = 18.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(m.fileName.orEmpty().ifBlank { mediaTitle(type, m) }, color = LifeColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val extra = listOfNotNull(m.durationMs?.let { ChatText.duration(it) }, m.size?.let { ChatText.size(it) }).joinToString(" · ")
                if (extra.isNotEmpty()) Text(extra, color = LifeColors.TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun mediaTitle(type: MediaType, m: ChatMessage? = null, fileName: String? = m?.fileName): String = when (type) {
    MediaType.Photo -> stringResource(R.string.chat_photo)
    MediaType.Video -> stringResource(R.string.chat_video)
    MediaType.Voice -> stringResource(R.string.chat_voice) + (m?.durationMs?.let { " · " + ChatText.duration(it) } ?: "")
    MediaType.File -> stringResource(R.string.chat_file, fileName.orEmpty().ifBlank { "file" })
}

/** A notice line: security key change or a group change. [who] null = this user. */
@Composable
internal fun noticeText(code: String, who: String?): String {
    val w = who ?: stringResource(R.string.chat_you_word)
    return when (code) {
        "group_created" -> stringResource(R.string.chat_group_created, w)
        "group_renamed" -> stringResource(R.string.chat_group_renamed, w)
        "group_added" -> stringResource(R.string.chat_group_added, w)
        "group_left" -> stringResource(R.string.chat_group_left, w)
        com.lifeos.app.data.chat.ChatEngine.RESEND_ASKED -> stringResource(R.string.chat_resend_asked)
        else -> stringResource(R.string.chat_security_changed, w)
    }
}

@Composable
private fun CallButton(icon: String, label: String, onClick: () -> Unit) {
    Text(
        icon, fontSize = 20.sp,
        modifier = Modifier.clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).padding(10.dp),
    )
}
