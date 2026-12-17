package com.lifeos.app.feature.call

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.core.ui.GlassCard
import com.lifeos.app.data.chat.ChatEngine
import com.lifeos.app.data.chat.ChatLink
import kotlinx.coroutines.launch

/**
 * Starts a call after asking for the microphone (and camera for video). Returns the function to
 * call with (peer, video); problems are reported as a string resource.
 */
@Composable
fun rememberDialer(container: AppContainer, onProblem: (Int) -> Unit): (String, Boolean) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by container.chat.state.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val dial = { peer: String, video: Boolean ->
        when (link) {
            ChatLink.NotSetUp -> onProblem(R.string.call_not_setup)
            ChatLink.Online -> { scope.launch { container.calls.dial(peer, video) }; Unit }
            else -> onProblem(R.string.call_offline)
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val p = pending ?: return@rememberLauncherForActivityResult
        if (r[Manifest.permission.RECORD_AUDIO] == true) dial(p.first, p.second) else onProblem(R.string.call_need_mic)
    }
    return { peer, video ->
        val need = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO)
        if (need.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) dial(peer, video)
        else { pending = peer to video; ask.launch(need) }
    }
}

/** Doctor's Home card: pick someone from chats and start an encrypted video call. */
@Composable
fun ConsultScreen(container: AppContainer, onBack: () -> Unit) {
    val p = LocalProfession.current
    val threads by container.database.chatDao().observeThreads().collectAsStateWithLifecycle(initialValue = null)
    var problem by remember { mutableStateOf<Int?>(null) }
    val call = rememberDialer(container) { problem = it }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = LifeColors.Text,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onBack).padding(10.dp),
            )
            Text(stringResource(R.string.consult_title), color = LifeColors.Text, fontFamily = Sora, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
        }
        Text(stringResource(R.string.consult_hint), color = LifeColors.TextMuted, fontSize = 13.sp)
        problem?.let { Text(stringResource(it), color = LifeColors.Danger, fontSize = 13.sp) }
        val people = threads.orEmpty().filter { ChatEngine.groupId(it.peer) == null }
        if (threads != null && people.isEmpty()) GlassCard { Text(stringResource(R.string.consult_empty), color = LifeColors.TextMuted, fontSize = 14.sp) }
        if (people.isNotEmpty()) GlassCard {
            people.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        Text(t.name.take(1).uppercase(), color = p.accent, fontWeight = FontWeight.Bold)
                    }
                    Text(t.name, color = LifeColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    Text("📞", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { problem = null; call(t.peer, false) }.padding(8.dp))
                    Text(
                        "🎥", fontSize = 20.sp,
                        modifier = Modifier.clip(CircleShape).background(p.accent.copy(alpha = 0.18f)).clickable { problem = null; call(t.peer, true) }.padding(8.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
