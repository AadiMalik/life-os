package com.lifeos.app.data.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/** A video sink whose target (a renderer on screen) can come and go. */
class SwitchableSink : VideoSink {
    @Volatile var target: VideoSink? = null
    override fun onFrame(frame: VideoFrame) { target?.onFrame(frame) }
}

/** One factory and one EGL context for the app's life (both are expensive). */
object WebRtc {
    val egl: EglBase by lazy { EglBase.create() }
    @Volatile private var factory: PeerConnectionFactory? = null
    val local = SwitchableSink()
    val remote = SwitchableSink()

    fun factory(context: Context): PeerConnectionFactory = factory ?: synchronized(this) {
        factory ?: run {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions())
            PeerConnectionFactory.builder()
                .setAudioDeviceModule(JavaAudioDeviceModule.builder(context.applicationContext).setUseHardwareAcousticEchoCanceler(true).setUseHardwareNoiseSuppressor(true).createAudioDeviceModule())
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                .createPeerConnectionFactory().also { factory = it }
        }
    }
}

/** [CallMedia] with WebRTC: Opus audio, VP8/H.264 video, DTLS-SRTP encryption between the phones. */
class WebRtcMedia(private val context: Context) : CallMedia {
    private val factory = WebRtc.factory(context)
    private var pc: PeerConnection? = null
    private var audio: AudioTrack? = null
    private var video: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private val gathered = CompletableDeferred<Unit>()
    private val state = Channel<Boolean>(Channel.CONFLATED)
    override val connected: Flow<Boolean> = state.receiveAsFlow()
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private fun connection(ice: List<IceServer>): PeerConnection {
        pc?.let { return it }
        val servers = ice.map { s ->
            PeerConnection.IceServer.builder(s.urls).apply {
                s.username?.let { setUsername(it) }
                s.credential?.let { setPassword(it) }
            }.createIceServer()
        }
        val config = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }
        val p = factory.createPeerConnection(config, Observer()) ?: throw IllegalStateException("no peer connection")
        pc = p
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        return p
    }

    private fun addTracks(p: PeerConnection, withVideo: Boolean) {
        val a = factory.createAudioTrack("a0", factory.createAudioSource(MediaConstraints()))
        audio = a
        p.addTrack(a, listOf("s0"))
        if (!withVideo) return
        val enumerator = Camera2Enumerator(context)
        val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) } ?: enumerator.deviceNames.firstOrNull() ?: return
        val cap = enumerator.createCapturer(name, null) ?: return
        val h = SurfaceTextureHelper.create("camera", WebRtc.egl.eglBaseContext)
        val source = factory.createVideoSource(false)
        cap.initialize(h, context, source.capturerObserver)
        cap.startCapture(1280, 720, 30)
        val v = factory.createVideoTrack("v0", source)
        v.addSink(WebRtc.local)
        p.addTrack(v, listOf("s0"))
        capturer = cap; helper = h; video = v
    }

    override suspend fun offer(video: Boolean, ice: List<IceServer>): String {
        val p = connection(ice)
        addTracks(p, video)
        val c = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", video.toString()))
        }
        val sdp = sdp { p.createOffer(it, c) }
        set { p.setLocalDescription(it, sdp) }
        return finished(p)
    }

    override suspend fun answer(offer: String, video: Boolean, ice: List<IceServer>): String {
        val p = connection(ice)
        set { p.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, offer)) }
        addTracks(p, video)
        val sdp = sdp { p.createAnswer(it, MediaConstraints()) }
        set { p.setLocalDescription(it, sdp) }
        return finished(p)
    }

    override suspend fun useAnswer(sdp: String) {
        val p = pc ?: return
        set { p.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, sdp)) }
    }

    /** Waits until every route is known (at most 5 s) and returns the description with them in it. */
    private suspend fun finished(p: PeerConnection): String {
        withTimeoutOrNull(5_000) { gathered.await() }
        return p.localDescription?.description ?: throw IllegalStateException("no description")
    }

    override fun setMuted(muted: Boolean) { audio?.setEnabled(!muted) }

    override fun setCamera(on: Boolean) {
        video?.setEnabled(on)
        runCatching { if (on) capturer?.startCapture(1280, 720, 30) else capturer?.stopCapture() }
    }

    override fun switchCamera() { capturer?.switchCamera(null) }

    @Suppress("DEPRECATION")
    override fun setSpeaker(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            if (on) audioManager.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { audioManager.setCommunicationDevice(it) }
            else audioManager.clearCommunicationDevice()
        } else audioManager.isSpeakerphoneOn = on
    }

    override fun close() {
        runCatching { capturer?.stopCapture() }
        capturer?.dispose(); capturer = null
        helper?.dispose(); helper = null
        video?.removeSink(WebRtc.local)
        pc?.dispose(); pc = null
        audio = null; video = null
        WebRtc.local.target = null; WebRtc.remote.target = null
        setSpeaker(false)
        audioManager.mode = AudioManager.MODE_NORMAL
        state.close()
    }

    private suspend fun sdp(make: (SdpObserver) -> Unit): SessionDescription = suspendCoroutine { c ->
        make(object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) = c.resume(d)
            override fun onCreateFailure(e: String?) = c.resumeWithException(IllegalStateException(e))
            override fun onSetSuccess() {}
            override fun onSetFailure(e: String?) {}
        })
    }

    private suspend fun set(make: (SdpObserver) -> Unit): Unit = suspendCoroutine { c ->
        make(object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) {}
            override fun onCreateFailure(e: String?) {}
            override fun onSetSuccess() = c.resume(Unit)
            override fun onSetFailure(e: String?) = c.resumeWithException(IllegalStateException(e))
        })
    }

    private inner class Observer : PeerConnection.Observer {
        override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) { if (s == PeerConnection.IceGatheringState.COMPLETE) gathered.complete(Unit) }
        override fun onConnectionChange(s: PeerConnection.PeerConnectionState) {
            when (s) {
                PeerConnection.PeerConnectionState.CONNECTED -> state.trySend(true)
                PeerConnection.PeerConnectionState.FAILED -> state.trySend(false)
                else -> {}
            }
        }
        override fun onTrack(t: RtpTransceiver) { (t.receiver.track() as? VideoTrack)?.addSink(WebRtc.remote) }
        override fun onSignalingChange(s: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(b: Boolean) {}
        override fun onIceCandidate(c: IceCandidate) {}
        override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
        override fun onAddStream(s: MediaStream) {}
        override fun onRemoveStream(s: MediaStream) {}
        override fun onDataChannel(d: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
    }
}
