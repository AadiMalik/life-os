package com.lifeos.app.domain

/**
 * A crash written down without anything personal: only exception types and code lines
 * (class, method, line). Exception messages are left out on purpose — they can hold a
 * name, a medicine, a file path or an email.
 */
object CrashReport {
    const val MAX_FRAMES = 40

    fun of(t: Throwable, version: String, sdk: Int, device: String, at: String): String = buildString {
        appendLine("Life OS $version · Android API $sdk · $device · $at")
        var e: Throwable? = t
        val seen = HashSet<Throwable>()
        var first = true
        while (e != null && seen.add(e)) {
            appendLine((if (first) "" else "Caused by: ") + e.javaClass.name)
            e.stackTrace.take(MAX_FRAMES).forEach { appendLine("  at " + frame(it)) }
            if (e.stackTrace.size > MAX_FRAMES) appendLine("  … ${e.stackTrace.size - MAX_FRAMES} more")
            first = false
            e = e.cause
        }
    }.trimEnd()

    /** No file names beyond the class (they match the class anyway), no messages. */
    fun frame(f: StackTraceElement): String = "${f.className}.${f.methodName}" + if (f.lineNumber >= 0) ":${f.lineNumber}" else ""

    /** A prefilled GitHub issue; the user reads it before pressing Submit. URLs over ~8 KB are cut. */
    fun issueUrl(repo: String, report: String): String {
        val title = "Crash: " + report.lineSequence().drop(1).firstOrNull().orEmpty().substringAfterLast('.')
        val body = "What were you doing when it closed? (optional)\n\n```\n" + report.take(5_500) + "\n```"
        return "https://github.com/$repo/issues/new?title=" + enc(title) + "&body=" + enc(body)
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
