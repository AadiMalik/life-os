package com.lifeos.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FamilyDao {
    @Query("SELECT * FROM family_members ORDER BY isSelf DESC, name")
    fun observeAll(): Flow<List<FamilyMember>>

    @Query("SELECT COUNT(*) FROM family_members")
    suspend fun count(): Int

    @Query("SELECT * FROM family_members WHERE id = :id")
    suspend fun get(id: Long): FamilyMember?

    @Query("UPDATE family_members SET caregiver = :uid WHERE id = :id")
    suspend fun setCaregiver(id: Long, uid: String?)

    @Insert
    suspend fun insert(member: FamilyMember): Long

    @Update
    suspend fun update(member: FamilyMember)
}

@Dao
interface MedicineDao {
    @Query("SELECT * FROM medicines WHERE memberId = :memberId AND active = 1 ORDER BY name")
    fun observeForMember(memberId: Long): Flow<List<Medicine>>

    @Query("SELECT * FROM medicines WHERE memberId = :memberId AND active = 0 ORDER BY name")
    fun observeStoppedForMember(memberId: Long): Flow<List<Medicine>>

    @Query("UPDATE medicines SET active = :active WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean)

    @Query("SELECT * FROM medicines WHERE active = 1")
    suspend fun allActive(): List<Medicine>

    @Query("SELECT * FROM medicines WHERE active = 1")
    fun observeAllActive(): Flow<List<Medicine>>

    @Insert
    suspend fun insert(medicine: Medicine): Long

    @Update
    suspend fun update(medicine: Medicine)

    @Query("SELECT * FROM dose_logs WHERE date = :date")
    fun observeLogsForDate(date: String): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs WHERE date = :date")
    suspend fun logsForDate(date: String): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE date BETWEEN :from AND :to")
    fun observeLogsBetween(from: String, to: String): Flow<List<DoseLog>>

    /** The first day each medicine was ticked: the calendar counts missed doses only from then on. */
    @Query("SELECT medicineId, MIN(date) AS date FROM dose_logs GROUP BY medicineId")
    fun observeFirstLogs(): Flow<List<FirstLog>>

    @Query("SELECT * FROM medicines WHERE id = :id")
    suspend fun get(id: Long): Medicine?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun logDose(log: DoseLog): Long

    @Query("DELETE FROM dose_logs WHERE medicineId = :medicineId AND date = :date AND time = :time")
    suspend fun unlogDose(medicineId: Long, date: String, time: String): Int

    /** One tablet used. Unknown stock (null) and empty stock stay as they are. */
    @Query("UPDATE medicines SET stock = stock - 1 WHERE id = :id AND stock > 0")
    suspend fun useOne(id: Long)

    /** A dose was un-ticked, so its tablet goes back. */
    @Query("UPDATE medicines SET stock = stock + 1 WHERE id = :id AND stock IS NOT NULL")
    suspend fun putBackOne(id: Long)
}

@Dao
interface RecordDao {
    @Query("SELECT * FROM medical_records WHERE memberId = :memberId ORDER BY date DESC, addedAtMillis DESC")
    fun observeForMember(memberId: Long): Flow<List<MedicalRecord>>

    @Query("SELECT * FROM medical_records WHERE id = :id")
    fun observe(id: Long): Flow<MedicalRecord?>

    @Query("SELECT * FROM medical_records WHERE id = :id")
    suspend fun get(id: Long): MedicalRecord?

    @Query("SELECT * FROM medical_records ORDER BY date DESC, addedAtMillis DESC LIMIT 1")
    suspend fun latest(): MedicalRecord?

    @Insert
    suspend fun insert(record: MedicalRecord): Long

    @Query("DELETE FROM medical_records WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VitalDao {
    @Query("SELECT * FROM vitals WHERE memberId = :memberId ORDER BY takenAtMillis DESC")
    fun observeForMember(memberId: Long): Flow<List<Vital>>

    @Query("SELECT * FROM vitals WHERE type = :type ORDER BY takenAtMillis DESC LIMIT 1")
    suspend fun latest(type: String): Vital?

    @Insert
    suspend fun insert(vital: Vital): Long

    @Query("DELETE FROM vitals WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface AppointmentDao {
    @Query("SELECT * FROM appointments WHERE memberId = :memberId ORDER BY atMillis")
    fun observeForMember(memberId: Long): Flow<List<Appointment>>

    /** Every family member's visits between two times (today's plan on Home). */
    @Query("SELECT * FROM appointments WHERE atMillis >= :from AND atMillis < :to ORDER BY atMillis")
    fun observeBetween(from: Long, to: Long): Flow<List<Appointment>>

    @Query("SELECT * FROM appointments WHERE done = 0")
    fun observeOpen(): Flow<List<Appointment>>

    @Query("SELECT * FROM appointments WHERE done = 0")
    suspend fun open(): List<Appointment>

    @Query("SELECT * FROM appointments WHERE id = :id")
    suspend fun get(id: Long): Appointment?

    @Insert
    suspend fun insert(a: Appointment): Long

    @Update
    suspend fun update(a: Appointment)

    @Query("DELETE FROM appointments WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VaccineDao {
    @Query("SELECT * FROM vaccine_doses WHERE memberId = :memberId")
    fun observeForMember(memberId: Long): Flow<List<VaccineDose>>

    @Query("SELECT * FROM vaccine_doses")
    fun observeAll(): Flow<List<VaccineDose>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(dose: VaccineDose)

    @Query("DELETE FROM vaccine_doses WHERE memberId = :memberId AND code = :code")
    suspend fun remove(memberId: Long, code: String)
}

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY COALESCE(value, 0) DESC, title")
    fun observeAll(): Flow<List<Asset>>

    @Query("SELECT * FROM assets WHERE id = :id")
    fun observe(id: Long): Flow<Asset?>

    @Query("SELECT * FROM assets WHERE id = :id")
    suspend fun get(id: Long): Asset?

    @Insert
    suspend fun insert(asset: Asset): Long

    @Update
    suspend fun update(asset: Asset)

    @Query("DELETE FROM assets WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ThingFileDao {
    @Query("SELECT * FROM thing_files WHERE ownerType = :type AND ownerId = :id ORDER BY addedAtMillis DESC")
    fun observeFor(type: String, id: Long): Flow<List<ThingFile>>

    @Query("SELECT * FROM thing_files WHERE ownerType = :type AND ownerId = :id")
    suspend fun filesFor(type: String, id: Long): List<ThingFile>

    @Query("SELECT ownerId, COUNT(*) AS n FROM thing_files WHERE ownerType = :type GROUP BY ownerId")
    fun observeCounts(type: String): Flow<List<FileCount>>

    @Query("SELECT * FROM thing_files WHERE id = :id")
    fun observe(id: Long): Flow<ThingFile?>

    @Query("SELECT * FROM thing_files WHERE id = :id")
    suspend fun get(id: Long): ThingFile?

    @Insert
    suspend fun insert(file: ThingFile): Long

    @Query("DELETE FROM thing_files WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM thing_files WHERE ownerType = :type AND ownerId = :id")
    suspend fun deleteFor(type: String, id: Long)
}

data class FileCount(val ownerId: Long, val n: Int)

@Dao
interface BillDao {
    @Query("SELECT * FROM bills WHERE paidDate IS NULL ORDER BY dueDate")
    fun observeUnpaid(): Flow<List<Bill>>

    @Query("SELECT * FROM bills WHERE paidDate IS NULL")
    suspend fun unpaid(): List<Bill>

    @Query("SELECT * FROM bills WHERE paidDate IS NOT NULL ORDER BY paidDate DESC, id DESC LIMIT :limit")
    fun observePaid(limit: Int = 50): Flow<List<Bill>>

    /** Earlier bills of the same company and reference, newest first. */
    @Query("SELECT * FROM bills WHERE title = :title AND reference = :reference AND id != :exceptId ORDER BY dueDate DESC LIMIT 24")
    fun observeHistory(title: String, reference: String, exceptId: Long): Flow<List<Bill>>

    @Query("SELECT * FROM bills WHERE dueDate BETWEEN :from AND :to AND paidDate IS NULL ORDER BY dueDate")
    fun observeDueBetween(from: String, to: String): Flow<List<Bill>>

    /** Paid or not, for the calendar. */
    @Query("SELECT * FROM bills WHERE dueDate BETWEEN :from AND :to ORDER BY dueDate")
    fun observeAllDueBetween(from: String, to: String): Flow<List<Bill>>

    @Query("SELECT * FROM bills WHERE paidDate BETWEEN :from AND :to ORDER BY paidDate DESC")
    fun observePaidBetween(from: String, to: String): Flow<List<Bill>>

    @Query("SELECT * FROM bills WHERE id = :id")
    fun observe(id: Long): Flow<Bill?>

    @Query("SELECT * FROM bills WHERE id = :id")
    suspend fun get(id: Long): Bill?

    @Insert
    suspend fun insert(bill: Bill): Long

    @Update
    suspend fun update(bill: Bill)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface DocumentDao {
    /** Soonest expiry first; documents without an expiry last. */
    @Query("SELECT * FROM documents ORDER BY expiryDate IS NULL, expiryDate, title")
    fun observeAll(): Flow<List<SavedDocument>>

    @Query("SELECT * FROM documents WHERE expiryDate IS NOT NULL")
    suspend fun withExpiry(): List<SavedDocument>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observe(id: Long): Flow<SavedDocument?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: Long): SavedDocument?

    @Insert
    suspend fun insert(doc: SavedDocument): Long

    @Update
    suspend fun update(doc: SavedDocument)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MoneyDao {
    @Query("SELECT * FROM money_entries WHERE date BETWEEN :from AND :to ORDER BY date DESC, id DESC")
    fun observeBetween(from: String, to: String): Flow<List<MoneyEntry>>

    @Query("SELECT * FROM money_entries WHERE id = :id")
    suspend fun get(id: Long): MoneyEntry?

    @Insert
    suspend fun insert(entry: MoneyEntry): Long

    @Update
    suspend fun update(entry: MoneyEntry)

    @Query("DELETE FROM money_entries WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_keys WHERE id = 1")
    suspend fun keys(): ChatKeys?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveKeys(keys: ChatKeys)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addPreKeys(keys: List<ChatPreKey>)

    @Query("SELECT * FROM chat_prekeys WHERE id = :id")
    suspend fun preKey(id: Int): ChatPreKey?

    @Query("DELETE FROM chat_prekeys WHERE id = :id")
    suspend fun deletePreKey(id: Int)

    @Query("SELECT * FROM chat_sessions WHERE peer = :peer")
    suspend fun session(peer: String): ChatSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(s: ChatSession)

    @Query("SELECT * FROM chat_contacts ORDER BY name")
    fun observeContacts(): Flow<List<ChatContact>>

    @Query("SELECT * FROM chat_contacts WHERE uid = :uid")
    suspend fun contact(uid: String): ChatContact?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveContact(c: ChatContact)

    @Query("SELECT * FROM chat_contacts WHERE uid = :uid")
    fun observeContact(uid: String): Flow<ChatContact?>

    @Query("UPDATE chat_contacts SET circle = :circle WHERE uid = :uid")
    suspend fun setCircle(uid: String, circle: String?)

    @Query("UPDATE chat_contacts SET name = :name WHERE uid = :uid")
    suspend fun setName(uid: String, name: String)

    @Query("UPDATE chat_contacts SET email = :email WHERE uid = :uid")
    suspend fun setEmail(uid: String, email: String)

    /** People known only by their id so far (someone new wrote first). */
    @Query("SELECT uid FROM chat_contacts WHERE name = uid")
    suspend fun unnamed(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(m: ChatMessage): Long

    @Query("SELECT * FROM chat_messages WHERE peer = :peer ORDER BY atMillis, id")
    fun observeThread(peer: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_messages WHERE fromMe = 1 AND status = 'Queued' ORDER BY id")
    suspend fun queued(): List<ChatMessage>

    @Query("UPDATE chat_messages SET status = :status WHERE fromMe = 1 AND clientId = :clientId")
    suspend fun setStatus(clientId: String, status: String)

    /** Only from Queued: the server's "sent" may already have arrived. */
    @Query("UPDATE chat_messages SET status = 'Sending' WHERE fromMe = 1 AND clientId = :clientId AND status = 'Queued'")
    suspend fun markSending(clientId: String)

    @Query("SELECT * FROM chat_messages WHERE id = :id")
    suspend fun message(id: Long): ChatMessage?

    /** Newest unread messages of a thread, for its notification. */
    @Query("SELECT * FROM chat_messages WHERE peer = :peer AND fromMe = 0 AND readAtMillis IS NULL AND kind != 'notice' ORDER BY atMillis DESC, id DESC LIMIT 6")
    suspend fun unreadForNotice(peer: String): List<ChatMessage>

    @Query("SELECT * FROM chat_messages WHERE fromMe = 1 AND clientId = :clientId")
    suspend fun mine(clientId: String): ChatMessage?

    @Query("SELECT * FROM chat_groups WHERE id = :id")
    suspend fun group(id: String): ChatGroup?

    @Query("SELECT * FROM chat_groups WHERE id = :id")
    fun observeGroup(id: String): Flow<ChatGroup?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveGroup(g: ChatGroup)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addDeliveries(d: List<ChatDelivery>)

    @Query("SELECT * FROM chat_deliveries WHERE serverId = :serverId")
    suspend fun delivery(serverId: String): ChatDelivery?

    @Query("SELECT * FROM chat_deliveries WHERE clientId = :clientId ORDER BY serverId")
    suspend fun deliveries(clientId: String): List<ChatDelivery>

    @Query("UPDATE chat_deliveries SET status = :status WHERE serverId = :serverId")
    suspend fun setDelivery(serverId: String, status: String)

    @Query("UPDATE chat_deliveries SET status = 'Queued' WHERE status = 'Sending'")
    suspend fun requeueDeliveries()

    @Query("UPDATE chat_deliveries SET status = 'Queued' WHERE clientId = :clientId AND status = 'Failed'")
    suspend fun retryDeliveries(clientId: String)

    @Query("UPDATE chat_messages SET mediaId = :mediaId, mediaKey = :key WHERE fromMe = 1 AND clientId = :clientId")
    suspend fun setUploaded(clientId: String, mediaId: String, key: ByteArray)

    @Query("UPDATE chat_messages SET localFile = :file WHERE id = :id")
    suspend fun setLocalFile(id: Long, file: String)

    @Query("UPDATE chat_messages SET mediaGone = 1 WHERE id = :id")
    suspend fun setMediaGone(id: Long)

    /** Received photos and voice notes still to fetch (small enough to fetch on their own). */
    @Query("SELECT * FROM chat_messages WHERE fromMe = 0 AND mediaId IS NOT NULL AND localFile IS NULL AND mediaGone = 0 AND mediaType IN ('Photo', 'Voice') AND COALESCE(size, 0) <= :maxBytes ORDER BY id")
    suspend fun autoDownloads(maxBytes: Long): List<ChatMessage>

    @Query("SELECT localFile FROM chat_messages WHERE localFile IS NOT NULL")
    suspend fun localFiles(): List<String>

    @Query("UPDATE chat_messages SET status = 'Queued' WHERE fromMe = 1 AND status = 'Sending'")
    suspend fun requeueSending()

    @Query("DELETE FROM chat_sessions WHERE peer = :peer")
    suspend fun deleteSession(peer: String)

    @Query("SELECT MAX(atMillis) FROM chat_messages WHERE peer = :peer AND fromMe = 1 AND kind = 'notice' AND text = :text")
    suspend fun lastOwnNoticeAt(peer: String, text: String): Long?

    /** When the newest message that could be read from [uid] was written (their clock), alone or in a group. */
    @Query("SELECT MAX(atMillis) FROM chat_messages WHERE fromMe = 0 AND kind != 'undecryptable' AND kind != 'notice' AND (peer = :uid OR sender = :uid)")
    suspend fun lastReadableFrom(uid: String): Long?

    /** Sends [peer] again what this phone already sent them after [since] (they could not open it). Same ids, so no duplicates. */
    @Query("UPDATE chat_messages SET status = 'Queued' WHERE fromMe = 1 AND peer = :peer AND kind != 'notice' AND status = 'Sent' AND atMillis > :since")
    suspend fun requeueSentTo(peer: String, since: Long)

    @Query(
        """UPDATE chat_deliveries SET status = 'Queued' WHERE member = :member AND status = 'Sent'
        AND clientId IN (SELECT clientId FROM chat_messages WHERE fromMe = 1 AND peer LIKE 'g:%' AND atMillis > :since)""",
    )
    suspend fun requeueDeliveriesTo(member: String, since: Long)

    @Query("UPDATE chat_messages SET status = 'Queued' WHERE fromMe = 1 AND clientId IN (SELECT clientId FROM chat_deliveries WHERE member = :member AND status = 'Queued')")
    suspend fun queueMessagesWithDeliveriesTo(member: String)

    @Query("UPDATE chat_messages SET readAtMillis = :at WHERE peer = :peer AND fromMe = 0 AND readAtMillis IS NULL")
    suspend fun markRead(peer: String, at: Long)

    /** The newest message of each conversation, with how many are unread. */
    @Query("""
        SELECT m.peer AS peer, COALESCE(c.name, g.name, m.peer) AS name, c.circle AS circle, m.mediaType AS lastMedia, COALESCE(sc.name, m.sender) AS lastSender, m.text AS lastText, m.kind AS lastKind, m.fromMe AS lastFromMe, m.atMillis AS atMillis,
          (SELECT COUNT(*) FROM chat_messages u WHERE u.peer = m.peer AND u.fromMe = 0 AND u.readAtMillis IS NULL) AS unread
        FROM chat_messages m LEFT JOIN chat_contacts c ON c.uid = m.peer LEFT JOIN chat_groups g ON 'g:' || g.id = m.peer LEFT JOIN chat_contacts sc ON sc.uid = m.sender
        WHERE m.id = (SELECT x.id FROM chat_messages x WHERE x.peer = m.peer ORDER BY x.atMillis DESC, x.id DESC LIMIT 1)
        ORDER BY m.atMillis DESC
    """)
    fun observeThreads(): Flow<List<ChatThreadRow>>
}

data class ChatThreadRow(val peer: String, val name: String, val circle: String?, val lastMedia: String?, val lastSender: String?, val lastText: String, val lastKind: String, val lastFromMe: Boolean, val atMillis: Long, val unread: Int)

@Dao
interface NoteDao {
    /** Pinned first, then the most recently changed. */
    @Query("SELECT * FROM notes ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeAll(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observe(id: Long): Flow<Note?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: Long): Note?

    @Insert
    suspend fun insert(note: Note): Long

    @Update
    suspend fun update(note: Note)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM note_items ORDER BY noteId, position")
    fun observeAllItems(): Flow<List<NoteItem>>

    @Query("SELECT * FROM note_items WHERE noteId = :noteId ORDER BY position")
    fun observeItems(noteId: Long): Flow<List<NoteItem>>

    @Query("SELECT * FROM note_items WHERE noteId = :noteId ORDER BY position")
    suspend fun items(noteId: Long): List<NoteItem>

    @Insert
    suspend fun insertItems(items: List<NoteItem>)

    @Query("DELETE FROM note_items WHERE noteId = :noteId")
    suspend fun clearItems(noteId: Long)

    @Query("DELETE FROM note_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("UPDATE note_items SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("UPDATE notes SET updatedAtMillis = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)
}

@Dao
interface ToolDao {
    @Query("SELECT * FROM tool_entries WHERE tool = :tool ORDER BY done, `group`, COALESCE(date, '9999'), weekday, time, title")
    fun observe(tool: String): Flow<List<ToolEntry>>

    @Query("SELECT * FROM tool_entries WHERE id = :id")
    suspend fun get(id: Long): ToolEntry?

    /** Dated entries in a range, and every weekly one (timetable), for the calendar. */
    @Query("SELECT * FROM tool_entries WHERE (date BETWEEN :from AND :to) OR weekday IS NOT NULL")
    fun observeForCalendar(from: String, to: String): Flow<List<ToolEntry>>

    @Insert
    suspend fun insert(e: ToolEntry): Long

    @Update
    suspend fun update(e: ToolEntry)

    @Query("DELETE FROM tool_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE tool_entries SET done = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("SELECT * FROM attendance WHERE date = :date")
    fun observeAttendance(date: String): Flow<List<Attendance>>

    @Query("SELECT * FROM attendance WHERE entryId = :entryId ORDER BY date DESC")
    fun observeAttendanceOf(entryId: Long): Flow<List<Attendance>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun mark(a: Attendance)

    @Query("DELETE FROM attendance WHERE entryId = :entryId AND date = :date")
    suspend fun unmark(entryId: Long, date: String)
}

@Dao
interface AssistantDao {
    @Query("SELECT * FROM assistant_turns ORDER BY id")
    fun observe(): Flow<List<AssistantTurn>>

    @Insert
    suspend fun insert(t: AssistantTurn): Long

    /** Keeps the newest [keep] turns so the history never grows without end. */
    @Query("DELETE FROM assistant_turns WHERE id NOT IN (SELECT id FROM assistant_turns ORDER BY id DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM assistant_turns")
    suspend fun clear()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY startDate, time")
    fun observeAll(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders")
    suspend fun all(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): Reminder?

    @Insert
    suspend fun insert(r: Reminder): Long

    @Update
    suspend fun update(r: Reminder)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM reminder_done WHERE date BETWEEN :from AND :to")
    fun observeDone(from: String, to: String): Flow<List<ReminderDone>>

    @Query("SELECT * FROM reminder_done")
    fun observeAllDone(): Flow<List<ReminderDone>>

    @Query("SELECT date FROM reminder_done WHERE reminderId = :id")
    suspend fun doneDates(id: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markDone(d: ReminderDone)

    @Query("DELETE FROM reminder_done WHERE reminderId = :id AND date = :date")
    suspend fun unmarkDone(id: Long, date: String)
}

data class FirstLog(val medicineId: Long, val date: String)
