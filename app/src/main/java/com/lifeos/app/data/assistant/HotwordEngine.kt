package com.lifeos.app.data.assistant

import android.content.Context
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import com.lifeos.app.domain.Hotword
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** Where the "Hey Life" model is and whether it is on. */
sealed interface HotwordModelState {
    data object Missing : HotwordModelState
    data class Downloading(val percent: Int) : HotwordModelState
    data object Ready : HotwordModelState
    data object Failed : HotwordModelState
}

/**
 * "Hey Life" while the app is open: Vosk listens on the phone for the wake word only (a
 * three-phrase grammar), nothing is recorded or sent. Off by default; the ~40 MB model is
 * downloaded once when the user turns it on.
 */
class HotwordEngine(private val context: Context, private val http: OkHttpClient) {
    private val prefs = context.getSharedPreferences("hotword", Context.MODE_PRIVATE)
    private val root = File(context.filesDir, "vosk")
    private val modelDir = File(root, Hotword.MODEL_DIR)
    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val enabled: StateFlow<Boolean> = _enabled
    private val _model = MutableStateFlow(if (ready()) HotwordModelState.Ready else HotwordModelState.Missing)
    val model: StateFlow<HotwordModelState> = _model
    /** Set when the wake word is heard; the app opens the assistant and clears it. */
    val heard = MutableStateFlow(false)
    private var service: SpeechService? = null
    @Volatile private var loaded: Model? = null

    private fun ready() = File(modelDir, "am/final.mdl").exists()

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        _enabled.value = on
        if (!on) stop()
    }

    /** Downloads and unpacks the model (Wi-Fi is better: about 40 MB). */
    suspend fun download() = withContext(Dispatchers.IO) {
        if (ready()) { _model.value = HotwordModelState.Ready; return@withContext }
        _model.value = HotwordModelState.Downloading(0)
        val tmp = File(context.cacheDir, "hotword.zip")
        try {
            http.newCall(Request.Builder().url(Hotword.MODEL_URL).build()).execute().use { res ->
                if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                val body = res.body ?: throw IOException("empty")
                val total = body.contentLength().takeIf { it > 0 } ?: Hotword.MODEL_BYTES
                body.byteStream().use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            _model.value = HotwordModelState.Downloading((done * 100 / total).toInt().coerceIn(0, 99))
                        }
                    }
                }
            }
            val staging = File(root, "staging").apply { deleteRecursively(); mkdirs() }
            ZipInputStream(tmp.inputStream().buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (!Hotword.safeEntry(e.name)) throw IOException("bad entry")
                    val f = File(staging, e.name)
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { zip.copyTo(it) } }
                }
            }
            modelDir.deleteRecursively()
            if (!File(staging, Hotword.MODEL_DIR).renameTo(modelDir)) throw IOException("unpack failed")
            staging.deleteRecursively()
            _model.value = if (ready()) HotwordModelState.Ready else HotwordModelState.Failed
        } catch (_: Exception) {
            _model.value = HotwordModelState.Failed
        } finally {
            tmp.delete()
        }
    }

    fun deleteModel() { stop(); loaded?.close(); loaded = null; modelDir.deleteRecursively(); _model.value = HotwordModelState.Missing }

    /** Battery saver on, or low and not charging. */
    fun batteryOk(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val bat = context.registerReceiver(null, IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val plugged = (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        return Hotword.shouldListen(true, true, true, true, false, pm.isPowerSaveMode, level * 100 / scale, plugged)
    }

    /** Starts listening (call on a background thread: loading the model takes a moment). */
    @Synchronized
    fun start() {
        if (service != null || !ready()) return
        val m = loaded ?: runCatching { Model(modelDir.absolutePath) }.getOrNull()?.also { loaded = it } ?: return
        val rec = runCatching { Recognizer(m, 16_000f, Hotword.GRAMMAR) }.getOrNull() ?: return
        val s = runCatching { SpeechService(rec, 16_000f) }.getOrNull() ?: return
        service = s
        s.startListening(object : RecognitionListener {
            override fun onPartialResult(hypothesis: String?) { if (hypothesis != null && Hotword.heard(hypothesis)) wake() }
            override fun onResult(hypothesis: String?) { if (hypothesis != null && Hotword.heard(hypothesis)) wake() }
            override fun onFinalResult(hypothesis: String?) {}
            override fun onError(exception: Exception?) { stop() }
            override fun onTimeout() { stop() }
        })
    }

    private fun wake() { stop(); heard.value = true }

    @Synchronized
    fun stop() {
        service?.let { runCatching { it.stop(); it.shutdown() } }
        service = null
    }
}
