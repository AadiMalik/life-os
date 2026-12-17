package com.lifeos.app.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.data.chat.ChatLink
import com.lifeos.app.data.db.ChatThreadRow
import com.lifeos.app.domain.chat.ChatCircle
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.ChatWhen
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatsViewModel(container: AppContainer) : ViewModel() {
    val link: StateFlow<ChatLink> = container.chat.state
    val signedIn: StateFlow<Boolean?> = container.auth.currentUser.map { it != null }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val rows: StateFlow<List<ChatThreadRow>?> = container.database.chatDao().observeThreads().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Someone new wrote first: fetch their name once online.
        viewModelScope.launch { link.filter { it == ChatLink.Online }.collect { container.chatDirectory.refreshNames() } }
    }
}

/** List filter: all, unread, or one of the circles. */
private sealed interface ChatFilter {
    data object All : ChatFilter
    data object Unread : ChatFilter
    data class Circle(val c: ChatCircle) : ChatFilter
}

private val filters = listOf(ChatFilter.All, ChatFilter.Unread) + ChatCircle.entries.map { ChatFilter.Circle(it) }

private fun ChatFilter.key() = when (this) { ChatFilter.All -> "all"; ChatFilter.Unread -> "unread"; is ChatFilter.Circle -> c.name }

@Composable
fun ChatCircle.label() = stringResource(when (this) { ChatCircle.Family -> R.string.circle_family; ChatCircle.Friends -> R.string.circle_friends; ChatCircle.Doctors -> R.string.circle_doctors })

@Composable
fun ChatsScreen(container: AppContainer, onOpen: (String) -> Unit, onNew: () -> Unit, onAccount: () -> Unit, now: Long = System.currentTimeMillis(), preview: Boolean = false) {
    val vm: ChatsViewModel = viewModel { ChatsViewModel(container) }
    val realLink by vm.link.collectAsStateWithLifecycle()
    val realSignedIn by vm.signedIn.collectAsStateWithLifecycle()
    // [preview]: screenshots show the connected look (no server or sign-in in tests).
    val link = if (preview) ChatLink.Online else realLink
    val signedIn = if (preview) true else realSignedIn
    val rows by vm.rows.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filterKey by rememberSaveable { mutableStateOf("all") }
    val p = LocalProfession.current
    val canChat = link != ChatLink.NotSetUp && signedIn == true

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chats_title), color = LifeColors.Text, fontFamily = Sora, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            LinkBadge(if (signedIn == false && link != ChatLink.NotSetUp) ChatLink.SignedOut else link)
            Spacer(Modifier.weight(1f))
            if (canChat) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(p.accent).clickable(onClick = onNew),
                    contentAlignment = Alignment.Center,
                ) { Text("+", color = Color(0xFF071018), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            }
        }
        SearchBox(query, { query = it })
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEach { f ->
                val on = f.key() == filterKey
                Box(
                    Modifier.height(36.dp).clip(RoundedCornerShape(999.dp))
                        .then(if (on) Modifier.background(p.accent) else Modifier.background(Color(0x0FFFFFFF)).border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(999.dp)))
                        .clickable { filterKey = f.key() }.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when (f) { ChatFilter.All -> stringResource(R.string.chat_filter_all); ChatFilter.Unread -> stringResource(R.string.chat_filter_unread); is ChatFilter.Circle -> f.c.label() },
                        color = if (on) Color(0xFF071018) else LifeColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val all = rows ?: emptyList()
        val shown = all.filter { r ->
            ChatText.matches(query, r.name, r.lastText) && when (filterKey) {
                "all" -> true
                "unread" -> r.unread > 0
                else -> r.circle == filterKey
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.accent.copy(alpha = 0.10f))
                        .border(1.dp, p.accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                ) { Text(stringResource(R.string.chat_7days), color = LifeColors.Text, fontSize = 12.sp, lineHeight = 16.sp) }
            }
            when {
                link == ChatLink.NotSetUp && all.isEmpty() -> item { Note(stringResource(R.string.chat_server_missing)) }
                signedIn == false -> item {
                    GlassCard(onClick = onAccount) {
                        Text(stringResource(R.string.chats_signin), color = LifeColors.Text, fontSize = 14.sp)
                        Text(stringResource(R.string.open), color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                rows != null && all.isEmpty() -> item { Note(stringResource(R.string.chat_empty)) }
                all.isNotEmpty() && shown.isEmpty() -> item { Note(stringResource(R.string.chat_none_match)) }
            }
            items(shown, key = { it.peer }) { r -> ThreadRow(r, now) { onOpen(r.peer) } }
        }
    }
}

@Composable
private fun Note(text: String) = GlassCard { Text(text, color = LifeColors.TextMuted, fontSize = 13.sp, lineHeight = 18.sp) }

@Composable
internal fun LinkBadge(link: ChatLink) {
    val (dot, text) = when (link) {
        ChatLink.Online -> Color(0xFF4ADE80) to stringResource(R.string.chat_online)
        ChatLink.Connecting -> Color(0xFFFCD34D) to stringResource(R.string.chat_connecting)
        ChatLink.Offline -> Color(0xFF94A3B8) to stringResource(R.string.chat_offline)
        ChatLink.SignedOut -> Color(0xFF94A3B8) to stringResource(R.string.chat_signed_out)
        ChatLink.NotSetUp -> Color(0xFF94A3B8) to stringResource(R.string.chat_not_set_up)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).then(if (link == ChatLink.Online) Modifier.shadow(6.dp, CircleShape, ambientColor = dot, spotColor = dot) else Modifier).clip(CircleShape).background(dot))
        Text(text, color = if (link == ChatLink.Online) Color(0xFF86EFAC) else LifeColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SearchBox(value: String, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x0FFFFFFF))
            .border(1.dp, LifeColors.GlassBorder, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text("⌕  " + stringResource(R.string.chat_search), color = LifeColors.TextMuted, fontSize = 14.sp)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = LifeColors.Text, fontSize = 14.sp), cursorBrush = SolidColor(LifeColors.Text), modifier = Modifier.fillMaxWidth())
    }
}

private val avatarColors = listOf(
    Color(0x38818CF8) to Color(0xFFA5B4FC), Color(0x332DD4BF) to Color(0xFF5EEAD4), Color(0x33F472B6) to Color(0xFFF9A8D4),
    Color(0x33FBBF24) to Color(0xFFFCD34D), Color(0x334ADE80) to Color(0xFF86EFAC), Color(0x3338BDF8) to Color(0xFF7DD3FC),
)

@Composable
internal fun Avatar(peer: String, name: String, size: Int = 46) {
    val (bg, fg) = avatarColors[Math.floorMod(peer.hashCode(), avatarColors.size)]
    Box(Modifier.size(size.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(ChatText.initial(name), color = fg, fontSize = (size * 0.38f).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun whenLabel(w: ChatWhen) = when (w) {
    is ChatWhen.Time -> w.text
    ChatWhen.Yesterday -> stringResource(R.string.chat_yesterday)
    is ChatWhen.Weekday -> w.text
    is ChatWhen.Date -> w.text
}

@Composable
private fun ThreadRow(r: ChatThreadRow, now: Long, onClick: () -> Unit) {
    val p = LocalProfession.current
    GlassCard(onClick = onClick, radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(r.peer, r.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(whenLabel(ChatText.label(r.atMillis, now)), color = if (r.unread > 0) p.accent else LifeColors.TextMuted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val last = when (r.lastKind) {
                        "call" -> com.lifeos.app.feature.call.callLogText(r.lastText)
                        "notice" -> noticeText(r.lastText, if (r.lastFromMe) null else r.lastSender ?: r.name)
                        "undecryptable" -> stringResource(R.string.chat_undecryptable)
                        else -> {
                            val body = com.lifeos.app.domain.chat.MediaType.fromName(r.lastMedia)?.let { mediaTitle(it, fileName = null).let { t -> if (r.lastText.isNotBlank()) "$t · ${r.lastText}" else t } } ?: r.lastText
                            if (r.lastFromMe) stringResource(R.string.chat_you, body) else if (r.lastSender != null) "${r.lastSender}: $body" else body
                        }
                    }
                    Text(last, color = LifeColors.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (r.unread > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.clip(RoundedCornerShape(10.dp)).background(p.accent).padding(horizontal = 7.dp, vertical = 1.dp)) {
                            Text(r.unread.toString(), color = Color(0xFF071018), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
