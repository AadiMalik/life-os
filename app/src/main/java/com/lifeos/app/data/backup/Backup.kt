package com.lifeos.app.data.backup

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import com.lifeos.app.core.theme.Profession
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.emergency.EmergencyStore
import com.lifeos.app.data.prefs.UserPrefs
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.SosContact
import com.lifeos.app.domain.backup.BackupCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupTooNewException : IOException("made by a newer version of Life OS")

/** What a restore brought back. */
data class Restored(val rows: Int, val files: Int, val createdAtMillis: Long)

/**
 * Everything on this phone in one password-sealed file the user keeps where they like
 * (normally their own Google Drive, picked in Android's save dialog): all records, medicines,
 * vitals, things, money, chat history and the files of records and chats, plus the profile and
 * SOS contacts. Not included: this phone's chat keys (a new phone makes its own), the app lock
 * PIN, and the sign-in.
 */
class Backup(
    private val db: () -> LifeOsDatabase,
    private val records: RecordFiles,
    private val chatFiles: RecordFiles,
    private val noteFiles: RecordFiles,
    private val prefs: UserPrefs,
    private val emergency: EmergencyStore,
    private val cacheDir: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val FORMAT = 1
        const val MIME = "application/octet-stream"
        /** Tables that belong to this phone only, or to Room itself. */
        val SKIP = setOf("android_metadata", "room_master_table", "sqlite_sequence", "chat_keys", "chat_prekeys", "chat_sessions", "chat_deliveries")
        private val ENTRY = Regex("(manifest|prefs)\\.json|db/[a-z_]+\\.json|files/(records|chat|notes)/[A-Za-z0-9-]+\\.[a-z]+")

        fun fileName(atMillis: Long): String =
            "LifeOS-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ENGLISH).format(java.util.Date(atMillis)) + ".lifeos"
    }

    private fun tables(): List<String> = db().openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
    }.filter { it !in SKIP && !it.startsWith("sqlite_") }.sorted()

    /** Writes the sealed backup to [out] (closed at the end). */
    suspend fun write(out: OutputStream, password: CharArray) = withContext(Dispatchers.IO) {
        BackupCrypto.seal(out, password).use { sealed ->
            ZipOutputStream(sealed).use { zip ->
                val sdb = db().openHelper.readableDatabase
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(JSONObject().put("format", FORMAT).put("dbVersion", sdb.version).put("createdAt", now()).toString().toByteArray())
                zip.closeEntry()
                for (t in tables()) {
                    zip.putNextEntry(ZipEntry("db/$t.json"))
                    val w = JsonWriter(OutputStreamWriter(KeepOpen(zip), Charsets.UTF_8))
                    w.beginArray()
                    sdb.query("SELECT * FROM `$t`").use { c -> while (c.moveToNext()) writeRow(w, c) }
                    w.endArray()
                    w.close()
                    zip.closeEntry()
                }
                for ((folder, files) in listOf("records" to records, "chat" to chatFiles, "notes" to noteFiles)) {
                    for (name in files.names()) {
                        val bytes = runCatching { files.read(name) }.getOrNull() ?: continue
                        zip.putNextEntry(ZipEntry("files/$folder/$name"))
                        zip.write(bytes)
                        zip.closeEntry()
                    }
                }
                val p = prefs.profile.first()
                val sos = JSONArray().also { a -> emergency.contacts.value.forEach { a.put(JSONObject().put("name", it.name).put("phone", it.phone)) } }
                zip.putNextEntry(ZipEntry("prefs.json"))
                zip.write(
                    JSONObject().put("name", p.name).put("profession", p.profession.name).put("onboarded", p.onboarded).put("elder", p.elderMode)
                        .put("sos", sos).put("lockMember", emergency.lockScreenMemberId ?: -1).toString().toByteArray(),
                )
                zip.closeEntry()
            }
        }
    }

    private fun writeRow(w: JsonWriter, c: Cursor) {
        w.beginObject()
        for (i in 0 until c.columnCount) {
            w.name(c.getColumnName(i))
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> w.nullValue()
                Cursor.FIELD_TYPE_INTEGER -> w.value(c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> w.value(c.getDouble(i))
                Cursor.FIELD_TYPE_BLOB -> { w.beginObject(); w.name("b64").value(Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP)); w.endObject() }
                else -> w.value(c.getString(i))
            }
        }
        w.endObject()
    }

    /**
     * Replaces what is on this phone with the backup. The whole file is opened and checked
     * first (password, damage, version); only then is anything changed, in one transaction.
     */
    suspend fun restore(input: InputStream, password: CharArray): Restored = withContext(Dispatchers.IO) {
        val tmp = File(cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            BackupCrypto.open(input, password).use { opened ->
                ZipInputStream(opened).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        if (e.isDirectory || !ENTRY.matches(e.name)) continue
                        val f = File(tmp, e.name).apply { parentFile?.mkdirs() }
                        f.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            val manifest = File(tmp, "manifest.json").takeIf { it.exists() }?.let { JSONObject(it.readText()) } ?: throw IOException("not a Life OS backup")
            val sdb = db().openHelper.writableDatabase
            if (manifest.optInt("format") != FORMAT || manifest.optInt("dbVersion") > sdb.version) throw BackupTooNewException()

            var rows = 0
            val current = tables()
            sdb.beginTransaction()
            try {
                sdb.execSQL("PRAGMA defer_foreign_keys = ON")
                for (t in current) sdb.execSQL("DELETE FROM `$t`")
                sdb.execSQL("DELETE FROM chat_deliveries")
                for (t in current) {
                    val f = File(tmp, "db/$t.json").takeIf { it.exists() } ?: continue
                    val columns = sdb.query("PRAGMA table_info(`$t`)").use { c -> buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) } }
                    JsonReader(f.reader()).use { r ->
                        r.beginArray()
                        while (r.hasNext()) {
                            sdb.insert(t, SQLiteDatabase.CONFLICT_REPLACE, readRow(r, columns))
                            rows++
                        }
                        r.endArray()
                    }
                }
                // Messages that were still on their way when the backup was made are not sent again by themselves.
                sdb.execSQL("UPDATE chat_messages SET status = 'Failed' WHERE fromMe = 1 AND status IN ('Queued', 'Sending')")
                sdb.setTransactionSuccessful()
            } finally { sdb.endTransaction() }
            db().invalidationTracker.refreshVersionsAsync()

            var files = 0
            for ((folder, store) in listOf("records" to records, "chat" to chatFiles, "notes" to noteFiles)) {
                store.deleteAll()
                File(tmp, "files/$folder").listFiles()?.forEach { store.restore(it.name, it.readBytes()); files++ }
            }
            File(tmp, "prefs.json").takeIf { it.exists() }?.let { JSONObject(it.readText()) }?.let { p ->
                if (p.optBoolean("onboarded")) {
                    prefs.save(p.optString("name"), Profession.fromKey(p.optString("profession")))
                    prefs.setElderMode(p.optBoolean("elder"))
                }
                val sos = p.optJSONArray("sos") ?: JSONArray()
                emergency.replaceAll((0 until sos.length()).map { sos.getJSONObject(it) }.map { SosContact(it.optString("name"), it.optString("phone")) }.filter { it.phone.isNotBlank() })
                emergency.lockScreenMemberId = p.optLong("lockMember", -1).takeIf { it >= 0 }
            }
            Restored(rows, files, manifest.optLong("createdAt"))
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun readRow(r: JsonReader, columns: Set<String>): ContentValues {
        val v = ContentValues()
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (name !in columns) { r.skipValue(); continue }
            when (r.peek()) {
                JsonToken.NULL -> { r.nextNull(); v.putNull(name) }
                JsonToken.NUMBER -> {
                    val s = r.nextString()
                    s.toLongOrNull()?.let { v.put(name, it) } ?: v.put(name, s.toDouble())
                }
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    var blob: ByteArray? = null
                    while (r.hasNext()) { if (r.nextName() == "b64") blob = Base64.decode(r.nextString(), Base64.NO_WRAP) else r.skipValue() }
                    r.endObject()
                    v.put(name, blob)
                }
                JsonToken.BOOLEAN -> v.put(name, if (r.nextBoolean()) 1 else 0)
                else -> v.put(name, r.nextString())
            }
        }
        r.endObject()
        return v
    }

    /** Lets a JsonWriter be closed without closing the zip under it. */
    private class KeepOpen(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }
}
