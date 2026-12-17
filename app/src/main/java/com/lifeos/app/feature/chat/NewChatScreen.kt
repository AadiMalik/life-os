package com.lifeos.app.feature.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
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
import com.lifeos.app.data.chat.ChatDirectory
import com.lifeos.app.data.chat.FoundPerson
import com.lifeos.app.domain.chat.ChatText
import com.lifeos.app.domain.chat.Invites
import com.lifeos.app.domain.chat.PhoneContact
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import com.lifeos.app.feature.things.Header
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface FindState {
    data object Idle : FindState
    data object Searching : FindState
    data object BadEmail : FindState
    data class NotFound(val email: String) : FindState
    data object Denied : FindState
    data object NoServer : FindState
    /** [people] are on Life OS; [invite] are contacts who are not (yet). */
    data class Found(val people: List<FoundPerson>, val invite: List<PhoneContact> = emptyList()) : FindState
}

class NewChatViewModel(private val directory: ChatDirectory) : ViewModel() {
    val state = MutableStateFlow<FindState>(FindState.Idle)

    /** One email typed by the user; opens the chat straight away when found. */
    fun findEmail(email: String, onFound: (String) -> Unit) {
        if (!ChatText.isEmail(email)) { state.value = FindState.BadEmail; return }
        search {
            val found = directory.find(listOf(email))
            if (found.isEmpty()) FindState.NotFound(ChatText.normalizeEmail(email)) else { onFound(found.first().uid); FindState.Idle }
        }
    }

    fun findContacts(contacts: List<PhoneContact>) = search {
        val found = directory.find(contacts.map { it.email })
        FindState.Found(found, Invites.notOnLifeOs(contacts, found.map { it.email }))
    }

    fun denied() { state.value = FindState.Denied }

    private fun search(block: suspend () -> FindState) {
        state.value = FindState.Searching
        viewModelScope.launch { state.value = try { block() } catch (_: Exception) { FindState.NoServer } }
    }
}

/** Every contact with an email address (read only on the phone). */
private fun contactEmails(context: Context): List<PhoneContact> {
    val out = mutableListOf<PhoneContact>()
    val cols = arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
    context.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, cols, null, null, null)?.use { c ->
        while (c.moveToNext()) c.getString(0)?.let { out += PhoneContact(c.getString(1).orEmpty(), it) }
    }
    return out
}

/** Opens the user's email app (to one person) or the share sheet (to anyone), with the invite text. */
internal fun invite(context: Context, email: String? = null) {
    val text = context.getString(R.string.invite_text, Invites.LINK)
    val intent = if (email != null) {
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(email)))
            .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.invite_subject)).putExtra(Intent.EXTRA_TEXT, text)
    } else {
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), context.getString(R.string.invite))
    }
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), context.getString(R.string.invite)))
    }
}

@Composable
fun NewChatScreen(container: AppContainer, onBack: () -> Unit, onOpen: (String) -> Unit, onNewGroup: () -> Unit = {}) {
    val vm: NewChatViewModel = viewModel { NewChatViewModel(container.chatDirectory) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = LocalProfession.current
    var email by rememberSaveable { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val readContacts = { scope.launch { vm.findContacts(withContext(Dispatchers.IO) { contactEmails(context) }) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) readContacts() else vm.denied() }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.chat_new), onBack)
        GlassCard(onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) readContacts()
            else ask.launch(Manifest.permission.READ_CONTACTS)
        }) {
            Text(stringResource(R.string.chat_find_contacts), color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.chat_find_contacts_body), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        GlassCard(onClick = onNewGroup) {
            Text(stringResource(R.string.chat_new_group), color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.chat_new_group_body), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        GlassCard(onClick = { invite(context) }) {
            Text(stringResource(R.string.invite_friends), color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.invite_friends_body), color = LifeColors.TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        SectionLabel(stringResource(R.string.chat_by_email))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.chat_email_hint)) }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.height(54.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                    .clickable { vm.findEmail(email, onOpen) }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.chat_find), color = Color(0xFF071018), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        when (val s = state) {
            FindState.Idle -> {}
            FindState.Searching -> Msg(stringResource(R.string.chat_searching))
            FindState.BadEmail -> Msg(stringResource(R.string.chat_bad_email), LifeColors.Danger)
            is FindState.NotFound -> {
                Msg(stringResource(R.string.chat_not_found))
                InviteRow(s.email, s.email) { invite(context, s.email) }
            }
            FindState.Denied -> Msg(stringResource(R.string.chat_contacts_denied))
            FindState.NoServer -> Msg(stringResource(R.string.chat_no_internet), LifeColors.Danger)
            is FindState.Found -> {
                if (s.people.isEmpty()) Msg(stringResource(R.string.chat_found_none))
                else SectionLabel(stringResource(R.string.chat_on_life_os))
                s.people.forEach { f ->
                    GlassCard(onClick = { onOpen(f.uid) }, radius = 18.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(f.uid, f.name, 40)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(f.name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(f.email, color = LifeColors.TextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (s.invite.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.invite_not_on))
                    s.invite.forEach { c -> InviteRow(c.name, c.email) { invite(context, c.email) } }
                }
            }
        }
    }
}

@Composable
private fun Msg(text: String, color: Color = LifeColors.TextMuted) = Text(text, color = color, fontSize = 13.sp, lineHeight = 18.sp)

class NewGroupViewModel(private val container: AppContainer) : ViewModel() {
    val contacts = container.database.chatDao().observeContacts()
    val problem = MutableStateFlow(false)

    fun create(name: String, members: Set<String>, onCreated: (String) -> Unit) {
        if (name.isBlank() || members.isEmpty()) { problem.value = true; return }
        viewModelScope.launch {
            val peer = try { container.chatEngine.createGroup(name, members.toList()) } catch (_: Exception) { problem.value = true; return@launch }
            container.chat.kick()
            onCreated(peer)
        }
    }
}

@Composable
fun NewGroupScreen(container: AppContainer, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val vm: NewGroupViewModel = viewModel { NewGroupViewModel(container) }
    val contacts by vm.contacts.collectAsStateWithLifecycle(emptyList())
    val problem by vm.problem.collectAsStateWithLifecycle()
    val p = LocalProfession.current
    var name by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // People known only by id have not been named yet; they can be added from their own chat later.
    val people = contacts.filter { it.name != it.uid }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(stringResource(R.string.chat_new_group), onBack)
        OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.chat_group_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SectionLabel(stringResource(R.string.chat_group_pick))
        if (people.isEmpty()) Msg(stringResource(R.string.chat_no_contacts_yet))
        people.forEach { c ->
            val on = c.uid in picked
            GlassCard(onClick = { picked = if (on) picked - c.uid else picked + c.uid }, radius = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.uid, c.name, 40)
                    Spacer(Modifier.width(12.dp))
                    Text(c.name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(24.dp).clip(RoundedCornerShape(7.dp))
                            .then(if (on) Modifier.background(p.accent) else Modifier.border(1.5.dp, LifeColors.GlassBorder, RoundedCornerShape(7.dp))),
                        contentAlignment = Alignment.Center,
                    ) { if (on) Text("✓", color = Color(0xFF071018), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
        if (problem) Msg(stringResource(R.string.chat_group_needs), LifeColors.Danger)
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                .clickable { vm.create(name, picked.toSet(), onCreated) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.chat_create_group), color = Color(0xFF071018), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun InviteRow(name: String, email: String, onInvite: () -> Unit) {
    val p = LocalProfession.current
    GlassCard(radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(email, name, 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (name != email) Text(email, color = LifeColors.TextMuted, fontSize = 12.sp, maxLines = 1)
            }
            Text(
                stringResource(R.string.invite), color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onInvite).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
