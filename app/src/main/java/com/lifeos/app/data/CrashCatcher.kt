package com.lifeos.app.data

import android.content.Context
import android.os.Build
import com.lifeos.app.BuildConfig
import com.lifeos.app.domain.CrashReport
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Keeps a scrubbed note of a crash on the phone (files/crash, the last 3). Nothing is sent:
 * Settings offers to open a prefilled GitHub issue that the user reads and submits themselves.
 */
class CrashCatcher(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "crash"))

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { save(e) }
            previous?.uncaughtException(thread, e)
        }
    }

    fun save(e: Throwable, now: LocalDateTime = LocalDateTime.now()) {
        dir.mkdirs()
        val at = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        val text = CrashReport.of(e, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT, "${Build.MANUFACTURER} ${Build.MODEL}", at)
        File(dir, "crash-${now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}.txt").writeText(text)
        reports().drop(KEEP).forEach { it.delete() }
    }

    /** Newest first. */
    fun reports(): List<File> = dir.listFiles { f -> f.name.startsWith("crash-") }.orEmpty().sortedByDescending { it.name }

    fun latest(): String? = reports().firstOrNull()?.readText()
    fun clear() { reports().forEach { it.delete() } }

    companion object { const val KEEP = 3 }
}
