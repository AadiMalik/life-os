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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifeos.app.AppContainer
import com.lifeos.app.R
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.core.theme.LocalProfession
import com.lifeos.app.core.theme.Sora
import com.lifeos.app.data.call.SwitchableSink
import com.lifeos.app.data.call.WebRtc
import com.lifeos.app.domain.chat.CallEnd
import com.lifeos.app.domain.chat.CallFlow
import com.lifeos.app.domain.chat.CallState
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

/** Shown over the whole app while a call rings, is on, or has just ended. */
@Composable
fun CallOverlay(container: AppContainer) {
    val calls = container.calls
    val state by calls.state.collectAsStateWithLifecycle()
    if (state is CallState.Idle) return
    val peer = state.peer ?: return
    val name by produceState(peer, peer) { value = container.database.chatDao().contact(peer)?.name ?: peer }
    val muted by calls.muted.collectAsStateWithLifecycle()
    val speaker by calls.speaker.collectAsStateWithLifecycle()
    val camera by calls.cameraOn.collectAsStateWithLifecycle()
    val acceptAsked by container.acceptCall.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val video = state.isVideo()
    val needed = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA) else arrayOf(Manifest.permission.RECORD_AUDIO)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.RECORD_AUDIO] == true) calls.accept() else calls.hangup()
    }
    val accept: () -> Unit = {
        if (needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) { calls.accept() } else ask.launch(needed)
    }
    LaunchedEffect(acceptAsked, state) {
        if (acceptAsked && state is CallState.Incoming) { container.acceptCall.value = false; accept() }
        if (state !is CallState.Incoming) container.acceptCall.value = false
    }
    LaunchedEffect(state) { if (state is CallState.Ended) { delay(2_500); calls.dismiss() } }

    CallContent(
        name = name, state = state, muted = muted, speaker = speaker, camera = camera,
        onAccept = accept, onHangup = { calls.hangup() }, onMute = calls::toggleMute, onSpeaker = calls::toggleSpeaker,
        onCamera = calls::toggleCamera, onFlip = calls::switchCamera, onClose = calls::dismiss,
        videoViews = video,
    )
}

/** The call screen itself (no WebRTC when [videoViews] is false, so it can be drawn in tests). */
@Composable
fun CallContent(
    name: String, state: CallState, muted: Boolean, speaker: Boolean, camera: Boolean,
    onAccept: () -> Unit, onHangup: () -> Unit, onMute: () -> Unit, onSpeaker: () -> Unit,
    onCamera: () -> Unit, onFlip: () -> Unit, onClose: () -> Unit, videoViews: Boolean, nowFixed: Long? = null,
) {
    val p = LocalProfession.current
    val video = state.isVideo()
    var now by remember { mutableLongStateOf(nowFixed ?: System.currentTimeMillis()) }
    LaunchedEffect(state, nowFixed) { if (nowFixed == null) while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val remoteShown = videoViews && video && state is CallState.Active
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.base, Color(0xFF020409)))).clickable(enabled = false) {}) {
        if (videoViews && video && state !is CallState.Ended && state !is CallState.Incoming) {
            if (remoteShown) VideoView(WebRtc.remote, mirror = false, overlay = false, Modifier.fillMaxSize())
            val small = if (remoteShown) Modifier.statusBarsPadding().padding(16.dp).size(110.dp, 160.dp).clip(RoundedCornerShape(16.dp)).align(Alignment.TopEnd) else Modifier.fillMaxSize()
            if (camera) VideoView(WebRtc.local, mirror = true, overlay = remoteShown, small)
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (remoteShown) 8.dp else 60.dp))
            if (!remoteShown) {
                Box(
                    Modifier.size(112.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, p.accent2))).padding(3.dp).clip(CircleShape).background(p.base),
                    contentAlignment = Alignment.Center,
                ) { Text(name.take(1).uppercase(), color = LifeColors.Text, fontFamily = Sora, fontSize = 44.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(20.dp))
            }
            Text(name, color = LifeColors.Text, fontFamily = Sora, fontSize = if (remoteShown) 18.sp else 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(statusLine(state, now), color = if (state is CallState.Ended && state.why != CallEnd.Done) LifeColors.Danger else LifeColors.TextMuted, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            when (state) {
                is CallState.Incoming -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    BigButton("✕", stringResource(R.string.call_decline), LifeColors.Danger, onHangup)
                    BigButton(if (video) "🎥" else "📞", stringResource(R.string.call_accept), LifeColors.Success, onAccept)
                }
                is CallState.Ended -> BigButton("✕", stringResource(R.string.call_close), Color(0x33FFFFFF), onClose)
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        SmallButton("🎙", stringResource(if (muted) R.string.call_unmute else R.string.call_mute), muted, onMute)
                        SmallButton("🔊", stringResource(R.string.call_speaker), speaker, onSpeaker)
                        if (video) {
                            SmallButton("📷", stringResource(R.string.call_camera), !camera, onCamera)
                            SmallButton("⟲", stringResource(R.string.call_flip), false, onFlip)
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    BigButton("✆", stringResource(R.string.call_hang_up), LifeColors.Danger, onHangup)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun statusLine(s: CallState, now: Long): String = when (s) {
    is CallState.Outgoing -> stringResource(R.string.call_calling)
    is CallState.Incoming -> stringResource(if (s.video) R.string.call_incoming_video else R.string.call_incoming_voice)
    is CallState.Connecting -> stringResource(R.string.call_connecting)
    is CallState.Active -> CallFlow.duration(((now - s.since) / 1000).coerceAtLeast(0))
    is CallState.Ended -> if (s.why == CallEnd.Done) stringResource(R.string.call_ended) + " · " + CallFlow.duration(s.seconds) else whyText(s.why)
    CallState.Idle -> ""
}

@Composable
fun whyText(why: CallEnd): String = stringResource(
    when (why) {
        CallEnd.Declined -> R.string.call_why_Declined
        CallEnd.Busy -> R.string.call_why_Busy
        CallEnd.Failed -> R.string.call_why_Failed
        CallEnd.Unanswered -> R.string.call_why_Unanswered
        CallEnd.Cancelled -> R.string.call_why_Cancelled
        CallEnd.Missed -> R.string.call_why_Missed
        CallEnd.Done -> R.string.call_ended
    },
)

/** "Missed video call", "Outgoing voice call · 2:05", "Video call · No answer". */
@Composable
fun callLogText(text: String): String {
    val l = CallFlow.parseLog(text) ?: return text
    if (!l.outgoing && l.why == CallEnd.Missed) {
        return stringResource(if (l.video) R.string.call_log_missed_video else R.string.call_log_missed_voice)
    }
    val base = stringResource(
        when {
            l.video && l.outgoing -> R.string.call_log_video_out
            l.video -> R.string.call_log_video_in
            l.outgoing -> R.string.call_log_voice_out
            else -> R.string.call_log_voice_in
        },
    )
    return base + " · " + if (l.why == CallEnd.Done) CallFlow.duration(l.seconds) else whyText(l.why)
}

@Composable
private fun BigButton(icon: String, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Text(icon, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = LifeColors.Text, fontSize = 13.sp)
    }
}

@Composable
private fun SmallButton(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalProfession.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(68.dp)) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(if (on) p.accent else Color(0x26FFFFFF)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text(icon, fontSize = 22.sp, color = if (on) LifeColors.OnAccent else LifeColors.Text) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = LifeColors.TextMuted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun VideoView(sink: SwitchableSink, mirror: Boolean, overlay: Boolean, modifier: Modifier) {
    AndroidView(
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(WebRtc.egl.eglBaseContext, null)
                setMirror(mirror)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                if (overlay) setZOrderMediaOverlay(true)
                sink.target = this
            }
        },
        onRelease = { r -> if (sink.target === r) sink.target = null; r.release() },
        modifier = modifier,
    )
}

fun CallState.isVideo(): Boolean = when (this) {
    is CallState.Outgoing -> video
    is CallState.Incoming -> video
    is CallState.Connecting -> video
    is CallState.Active -> video
    is CallState.Ended -> video
    CallState.Idle -> false
}
