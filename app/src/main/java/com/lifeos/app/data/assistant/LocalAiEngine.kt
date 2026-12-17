package com.lifeos.app.data.assistant

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.domain.LocalAi
import com.lifeos.app.domain.MedicineSchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class LocalAiState { Lite, NoModel, Copying, Ready, Failed }

/**
 * Optional free-form answers from a language model that runs on the phone (MediaPipe LLM
 * Inference). The user adds a model file (.task, e.g. Gemma 3 1B); it is copied into app
 * storage and never leaves the phone. Phones under ~6 GB RAM stay in lite mode.
 */
class LocalAiEngine(private val context: Context, private val db: () -> LifeOsDatabase) {
    private val dir = File(context.filesDir, "llm")
    private val model = File(dir, "model.task")
    val capable: Boolean = run {
        val mi = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        LocalAi.capable(mi.totalMem, Build.SUPPORTED_ABIS.toList())
    }
    private val _state = MutableStateFlow(initial())
    val state: StateFlow<LocalAiState> = _state
    private var llm: LlmInference? = null
    private val lock = Mutex()

    private fun initial() = when {
        !capable -> LocalAiState.Lite
        model.length() > 0 -> LocalAiState.Ready
        else -> LocalAiState.NoModel
    }

    /** Copies the chosen model file in (it can be over a gigabyte). */
    suspend fun import(uri: Uri) = withContext(Dispatchers.IO) {
        if (!capable) return@withContext
        _state.value = LocalAiState.Copying
        lock.withLock { llm?.close(); llm = null }
        val tmp = File(dir, "incoming.task")
        try {
            dir.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } } ?: throw IllegalStateException("cannot read")
            if (tmp.length() < 50L * 1024 * 1024) throw IllegalStateException("too small to be a model")
            model.delete()
            if (!tmp.renameTo(model)) throw IllegalStateException("move failed")
            _state.value = LocalAiState.Ready
        } catch (_: Exception) {
            tmp.delete()
            _state.value = if (model.length() > 0) LocalAiState.Ready else LocalAiState.Failed
        }
    }

    suspend fun remove() = withContext(Dispatchers.IO) {
        lock.withLock { llm?.close(); llm = null }
        dir.deleteRecursively()
        _state.value = initial()
    }

    val ready: Boolean get() = _state.value == LocalAiState.Ready

    /** Null when there is no model or it could not answer. */
    suspend fun ask(question: String, urdu: Boolean, now: LocalDateTime = LocalDateTime.now(), reply: com.lifeos.app.domain.ReplyLanguage = com.lifeos.app.domain.ReplyLanguage.App): String? = withContext(Dispatchers.Default) {
        if (!ready) return@withContext null
        val prompt = LocalAi.prompt(facts(now), question, urdu, reply)
        lock.withLock {
            runCatching {
                val m = llm ?: LlmInference.createFromOptions(
                    context, LlmInference.LlmInferenceOptions.builder().setModelPath(model.absolutePath).setMaxTokens(1280).setMaxTopK(40).build(),
                ).also { llm = it }
                LocalAi.clean(m.generateResponse(prompt))
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    /** Plain sentences from the user's own data: what the model may use, and nothing else. */
    suspend fun facts(now: LocalDateTime): List<String> {
        val d = db()
        val zone = ZoneId.systemDefault()
        val day = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
        val out = mutableListOf("Today: " + now.format(day) + ", time " + MedicineSchedule.format(now.toLocalTime()))
        val members = d.familyDao().observeAll().first()
        val names = members.associate { it.id to it.name }
        members.forEach { m ->
            out += buildString {
                append("Family member: ${m.name} (${m.relation})")
                m.bloodGroup?.let { append(", blood group $it") }
                m.conditions?.takeIf { it.isNotBlank() }?.let { append(", conditions: $it") }
                m.allergies?.takeIf { it.isNotBlank() }?.let { append(", allergies: $it") }
            }
        }
        d.medicineDao().allActive().forEach { med ->
            out += "${names[med.memberId] ?: "Someone"} takes ${med.name} ${med.dose} at ${med.times}" + (med.instructions.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
                (med.stock?.let { ", $it left" } ?: "")
        }
        val taken = d.medicineDao().logsForDate(now.toLocalDate().toString())
        if (taken.isNotEmpty()) out += "Doses marked taken today: ${taken.size}"
        d.billDao().unpaid().sortedBy { it.dueDate }.take(10).forEach { b ->
            out += "Unpaid bill: ${b.title}" + (b.amount?.let { ", Rs $it" } ?: "") + ", due ${LocalDate.parse(b.dueDate).format(day)}"
        }
        d.appointmentDao().observeOpen().first().filter { it.atMillis >= System.currentTimeMillis() - 86_400_000 }.sortedBy { it.atMillis }.take(8).forEach { a ->
            val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(a.atMillis), zone)
            out += "Appointment: ${names[a.memberId] ?: ""} with ${a.title}" + (a.place.takeIf { it.isNotBlank() }?.let { " at $it" } ?: "") + " on ${at.format(day)} ${MedicineSchedule.format(at.toLocalTime())}"
        }
        com.lifeos.app.domain.VitalType.entries.forEach { t ->
            d.vitalDao().latest(t.name)?.let { v ->
                val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(v.takenAtMillis), zone)
                val value = if (v.value2 != null) "${v.value.toInt()}/${v.value2.toInt()}" else v.value.toString().removeSuffix(".0")
                out += "Latest ${t.name} of ${names[v.memberId] ?: "someone"}: $value ${t.unit} on ${at.format(day)}"
            }
        }
        d.documentDao().observeAll().first().filter { it.expiryDate != null }.sortedBy { it.expiryDate }.take(8).forEach { doc ->
            out += "Document ${doc.title}" + (doc.holder.takeIf { it.isNotBlank() }?.let { " of $it" } ?: "") + " expires ${LocalDate.parse(doc.expiryDate).format(day)}"
        }
        return out
    }
}
