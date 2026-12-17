package com.lifeos.app.data.notes

import androidx.room.withTransaction
import com.lifeos.app.data.db.LifeOsDatabase
import com.lifeos.app.data.db.Note
import com.lifeos.app.data.db.NoteItem
import com.lifeos.app.data.records.RecordFiles
import com.lifeos.app.domain.NoteKind
import com.lifeos.app.domain.Notes
import com.lifeos.app.domain.TodoLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves notes, lists and voice notes; voice files are sealed in `files/notes` like record files. */
class NoteStore(private val db: () -> LifeOsDatabase, private val files: RecordFiles, private val now: () -> Long = System::currentTimeMillis) {
    private val dao get() = db().noteDao()

    /** Creates ([id] 0) or saves a text note. An empty new note is not kept. Returns its id, or 0. */
    suspend fun saveText(id: Long, title: String, body: String): Long {
        val t = title.trim().take(200)
        val b = body.take(Notes.MAX_TEXT)
        if (id == 0L) {
            if (t.isEmpty() && b.isBlank()) return 0
            return dao.insert(Note(kind = NoteKind.Text.name, title = t, body = b, createdAtMillis = now(), updatedAtMillis = now()))
        }
        val n = dao.get(id) ?: return 0
        if (n.title != t || n.body != b) dao.update(n.copy(title = t, body = b, updatedAtMillis = now()))
        return id
    }

    /** Creates or saves a to-do list with exactly these items, in this order. */
    suspend fun saveList(id: Long, title: String, lines: List<TodoLine>): Long = db().withTransaction {
        val t = title.trim().take(200)
        val items = lines.filter { it.text.isNotBlank() }.take(Notes.MAX_ITEMS)
        val noteId = if (id == 0L) {
            if (t.isEmpty() && items.isEmpty()) return@withTransaction 0L
            dao.insert(Note(kind = NoteKind.List.name, title = t, createdAtMillis = now(), updatedAtMillis = now()))
        } else {
            val n = dao.get(id) ?: return@withTransaction 0L
            dao.update(n.copy(title = t, updatedAtMillis = now()))
            dao.clearItems(id)
            id
        }
        dao.insertItems(items.mapIndexed { i, l -> NoteItem(noteId = noteId, text = l.text.trim().take(500), done = l.done, position = i) })
        noteId
    }

    suspend fun setDone(item: NoteItem, done: Boolean) {
        dao.setDone(item.id, done)
        dao.touch(item.noteId, now())
    }

    /** Saves a recording as a new voice note. */
    suspend fun saveVoice(bytes: ByteArray, durationMs: Long, title: String = ""): Long {
        val name = withContext(Dispatchers.IO) { files.save(bytes, "audio/mp4") }
        return dao.insert(Note(kind = NoteKind.Voice.name, title = title.trim().take(200), voiceFile = name, durationMs = durationMs, createdAtMillis = now(), updatedAtMillis = now()))
    }

    suspend fun rename(id: Long, title: String) {
        val n = dao.get(id) ?: return
        dao.update(n.copy(title = title.trim().take(200), updatedAtMillis = now()))
    }

    suspend fun setPinned(id: Long, pinned: Boolean) {
        val n = dao.get(id) ?: return
        dao.update(n.copy(pinned = pinned))
    }

    suspend fun voice(note: Note): ByteArray? = note.voiceFile?.let { f -> withContext(Dispatchers.IO) { runCatching { files.read(f) }.getOrNull() } }

    /** Deletes the note, its items and its recording. */
    suspend fun delete(id: Long) {
        val n = dao.get(id) ?: return
        dao.delete(id)
        n.voiceFile?.let { runCatching { files.delete(it) } }
    }
}
