package com.lifeos.app.feature.chat

import androidx.compose.foundation.background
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatThreadViewModel(private val container: AppContainer, private val peer: String) : ViewModel() {
    private val dao = container.database.chatDao()
    val link: StateFlow<ChatLink> = container.chat.state
    val contact: StateFlow<ChatContact?> = dao.observeContact(peer).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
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
    val name = contact?.name ?: peer
    val list = messages ?: emptyList()
    val listState = rememberLazyListState()
    LaunchedEffect(list.size) { if (list.isNotEmpty()) listState.scrollToItem(list.size) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = LifeColors.Text, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(horizontal = 10.dp))
            Avatar(peer, name, 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { menu = true }) {
                Text(name, color = LifeColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinkBadge(link)
                    ChatCircle.fromName(contact?.circle)?.let { Text("  ·  " + it.label(), color = LifeColors.TextMuted, fontSize = 11.sp) }
                }
                DropdownMenu(menu, { menu = false }) {
                    Text(stringResource(R.string.chat_circle), color = LifeColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    ChatCircle.entries.forEach { c -> DropdownMenuItem(text = { Text(c.label()) }, onClick = { menu = false; vm.setCircle(c) }) }
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_circle_none)) }, onClick = { menu = false; vm.setCircle(null) })
                }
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
            items(list, key = { it.id }) { m -> Bubble(m, name, online = link == ChatLink.Online) { vm.retry(m.clientId) } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Bottom) {
            Box(
                Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(Color(0x14FFFFFF))
                    .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(23.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draft.isEmpty()) Text(stringResource(R.string.chat_type), color = LifeColors.TextMuted, fontSize = 15.sp)
                BasicTextField(draft, { draft = it.take(com.lifeos.app.domain.chat.ChatPayload.MAX_TEXT) }, textStyle = TextStyle(color = LifeColors.Text, fontSize = 15.sp), cursorBrush = SolidColor(LifeColors.Text), maxLines = 5, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(8.dp))
            val can = draft.isNotBlank()
            Box(
                Modifier.size(46.dp).clip(CircleShape)
                    .background(if (can) Brush.linearGradient(listOf(p.accent, p.accent2)) else Brush.linearGradient(listOf(Color(0x22FFFFFF), Color(0x22FFFFFF))))
                    .clickable(enabled = can) { vm.send(draft); draft = "" },
                contentAlignment = Alignment.Center,
            ) { Text("➤", color = if (can) Color(0xFF071018) else LifeColors.TextMuted, fontSize = 18.sp) }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage, name: String, online: Boolean, onRetry: () -> Unit) {
    val p = LocalProfession.current
    if (m.kind == "notice") {
        Text(
            stringResource(R.string.chat_security_changed, name), color = Color(0xFFFCD34D), fontSize = 12.sp, textAlign = TextAlign.Center,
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
            if (m.kind == "undecryptable") Text(stringResource(R.string.chat_undecryptable), color = LifeColors.TextMuted, fontSize = 14.sp)
            else Text(m.text, color = LifeColors.Text, fontSize = 15.sp, lineHeight = 20.sp)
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
