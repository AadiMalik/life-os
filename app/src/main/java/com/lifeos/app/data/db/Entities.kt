package com.lifeos.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A person whose health and records this phone keeps: the user or a family member. */
@Entity(tableName = "family_members")
data class FamilyMember(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val relation: String,
    val bloodGroup: String? = null,
    val allergies: String? = null,
    val conditions: String? = null,
    val emergencyPhone: String? = null,
    val isSelf: Boolean = false,
    /** ISO date; lets the app show a child's vaccination schedule. Added in database version 5. */
    val birthDate: String? = null,
    /** Chat id of the family member told over chat when a dose is missed (caregiver mode); null = off. Added in version 15. */
    val caregiver: String? = null,
)

/**
 * A medicine with its daily dose times. [times] holds "HH:mm" values separated by commas.
 * Doses are only saved after the user confirms them, never straight from a scan.
 */
@Entity(
    tableName = "medicines",
    foreignKeys = [ForeignKey(FamilyMember::class, ["id"], ["memberId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("memberId")],
)
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    val name: String,
    val dose: String,
    val instructions: String,
    val times: String,
    val stock: Int? = null,
    val active: Boolean = true,
)

@Entity(
    tableName = "dose_logs",
    foreignKeys = [ForeignKey(Medicine::class, ["id"], ["medicineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["medicineId", "date", "time"], unique = true)],
)
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    /** ISO date, e.g. 2026-12-16. */
    val date: String,
    /** "HH:mm" of the scheduled dose. */
    val time: String,
    val takenAtMillis: Long,
)

/**
 * A prescription, report or X-ray photo/PDF saved for a family member. The file itself is in
 * the app's private storage ([fileName] inside `files/records`), encrypted when the database is.
 */
@Entity(
    tableName = "medical_records",
    foreignKeys = [ForeignKey(FamilyMember::class, ["id"], ["memberId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("memberId")],
)
data class MedicalRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    val title: String,
    /** A [com.lifeos.app.domain.RecordKind] name. */
    val kind: String,
    /** ISO date the record is from (not when it was added). */
    val date: String,
    val fileName: String,
    val mimeType: String,
    val note: String = "",
    val addedAtMillis: Long,
)

/** One reading: blood sugar, blood pressure (value = systolic, value2 = diastolic) or weight. */
@Entity(
    tableName = "vitals",
    foreignKeys = [ForeignKey(FamilyMember::class, ["id"], ["memberId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["memberId", "type", "takenAtMillis"])],
)
data class Vital(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    /** A [com.lifeos.app.domain.VitalType] name. */
    val type: String,
    val value: Double,
    val value2: Double? = null,
    /** For sugar: a [com.lifeos.app.domain.SugarTiming] name. */
    val timing: String? = null,
    val takenAtMillis: Long,
    val note: String = "",
)

/** A doctor's visit. [remindBefore] is minutes before [atMillis]; null means no reminder. */
@Entity(
    tableName = "appointments",
    foreignKeys = [ForeignKey(FamilyMember::class, ["id"], ["memberId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("memberId"), Index("atMillis")],
)
data class Appointment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    /** Doctor or purpose, e.g. "Dr. Saima (sugar check)". */
    val title: String,
    val place: String = "",
    val atMillis: Long,
    val remindBefore: Int? = 60,
    val note: String = "",
    val done: Boolean = false,
)

/** A vaccine dose a child has had. [code] is from [com.lifeos.app.domain.EpiSchedule], e.g. "Penta-1". */
@Entity(
    tableName = "vaccine_doses",
    foreignKeys = [ForeignKey(FamilyMember::class, ["id"], ["memberId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["memberId", "code"], unique = true)],
)
data class VaccineDose(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    val code: String,
    /** ISO date it was given. */
    val givenDate: String,
)

/** Something the family owns: a car, house, gold, a TV. [value] is in rupees. Added in database version 6. */
@Entity(tableName = "assets")
data class Asset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** A [com.lifeos.app.domain.AssetKind] name. */
    val kind: String,
    val title: String,
    /** Short detail such as a number plate, "10 marla" or "4.5 tola · 22K". */
    val detail: String = "",
    val value: Long? = null,
    /** ISO dates. */
    val purchaseDate: String? = null,
    val warrantyUntil: String? = null,
    val note: String = "",
    val addedAtMillis: Long,
)

/**
 * A photo or document attached to an asset (and later to bills and documents). The file lives,
 * encrypted like medical records, in private storage. [ownerType] is "asset", "document" or "bill".
 */
@Entity(tableName = "thing_files", indices = [Index(value = ["ownerType", "ownerId"])])
data class ThingFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerType: String,
    val ownerId: Long,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val addedAtMillis: Long,
)

/**
 * A bill to pay. Amounts are rupees. [paidDate] is set when it is paid; paid bills are the
 * history. With [repeatMonthly], paying it adds next month's bill. Added in database version 7.
 */
@Entity(tableName = "bills", indices = [Index("dueDate"), Index("paidDate")])
data class Bill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** A [com.lifeos.app.domain.BillKind] name. */
    val kind: String,
    /** Company or a name, e.g. "LESCO" or "School fee (Ali)". */
    val title: String,
    val reference: String = "",
    val amount: Long? = null,
    val amountAfterDue: Long? = null,
    /** ISO date. */
    val dueDate: String,
    /** "2026-12" billing month, if known. */
    val month: String? = null,
    val paidDate: String? = null,
    val paidAmount: Long? = null,
    val repeatMonthly: Boolean = false,
    val remindDaysBefore: Int = 2,
    val note: String = "",
    val addedAtMillis: Long,
)

/** CNIC, passport, licence, registration, insurance...: its number, holder and expiry. Files are [ThingFile]s with owner "document". */
@Entity(tableName = "documents")
data class SavedDocument(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** A [com.lifeos.app.domain.DocKind] name. */
    val kind: String,
    /** e.g. "Passport" or "Car insurance · Corolla 2021". */
    val title: String,
    val number: String = "",
    /** Whose document it is, as written on it. */
    val holder: String = "",
    /** ISO dates. */
    val issuedDate: String? = null,
    val expiryDate: String? = null,
    val remindDaysBefore: Int = 30,
    val note: String = "",
    val addedAtMillis: Long,
)

/** Money typed in by hand: an expense or income. Paid bills count as expenses on their own, from [Bill]. */
@Entity(tableName = "money_entries")
data class MoneyEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val income: Boolean,
    /** Rupees, always positive. */
    val amount: Long,
    /** A [com.lifeos.app.domain.MoneyCategory] name. */
    val category: String,
    val note: String = "",
    /** ISO date. */
    val date: String,
    val addedAtMillis: Long,
)

/** This phone's chat keys (one row). Private keys live only here, in the encrypted database. */
@Entity(tableName = "chat_keys")
data class ChatKeys(
    @PrimaryKey val id: Int = 1,
    /** [com.lifeos.app.domain.chat.IdentityKeys.serialize]. */
    val identity: ByteArray,
    val registrationId: Int,
    val signedPreKeyId: Int,
    val signedPreKeyPriv: ByteArray,
    val signedPreKeyAtMillis: Long,
    val nextOneTimeId: Int,
    /** False until the server has the public half. */
    val published: Boolean = false,
)

/** A one-time prekey's private half, deleted once someone has used it. */
@Entity(tableName = "chat_prekeys")
data class ChatPreKey(@PrimaryKey val id: Int, val priv: ByteArray)

/** The Double Ratchet state with one person. */
@Entity(tableName = "chat_sessions")
data class ChatSession(@PrimaryKey val peer: String, val state: ByteArray, val identityKey: ByteArray, val updatedAtMillis: Long)

/** Someone this user can chat with (found on Life OS). */
@Entity(tableName = "chat_contacts")
data class ChatContact(
    @PrimaryKey val uid: String,
    val name: String,
    /** Their identity key the first time we saw it; a change is shown in the chat. */
    val identityKey: ByteArray? = null,
    val addedAtMillis: Long,
    /** [com.lifeos.app.domain.chat.ChatCircle] name, for the list filters; null = none. */
    val circle: String? = null,
    /** Their email as this phone knew it when they were found (stays on the phone); used to find their number for WhatsApp. */
    val email: String? = null,
)

/** One chat message, sent or received. Kept on the phone (the server deletes its copy). */
@Entity(tableName = "chat_messages", indices = [Index(value = ["clientId", "fromMe", "peer"], unique = true), Index("peer")])
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The sender's message id (also the server's resend-safe id). */
    val clientId: String,
    val peer: String,
    val fromMe: Boolean,
    /** "text", "notice" (safety or system line) or "undecryptable". */
    val kind: String = "text",
    val text: String = "",
    /** [com.lifeos.app.domain.chat.MessageStatus] name. */
    val status: String,
    val atMillis: Long,
    val readAtMillis: Long? = null,
    /** [com.lifeos.app.domain.chat.MediaType] name when the message is a file; [text] is then its caption. */
    val mediaType: String? = null,
    /** The sealed file's id on the server (set once uploaded / as received). */
    val mediaId: String? = null,
    /** The file's own AES key (only ever inside the encrypted database and the encrypted message). */
    val mediaKey: ByteArray? = null,
    val mime: String? = null,
    val fileName: String? = null,
    val size: Long? = null,
    val durationMs: Long? = null,
    /** The file on this phone ([com.lifeos.app.data.records.RecordFiles] name), once there. */
    val localFile: String? = null,
    /** The server no longer has it (older than 7 days) and this phone never got it. */
    @androidx.room.ColumnInfo(defaultValue = "0") val mediaGone: Boolean = false,
    /** In a group ([peer] = "g:" + group id): who wrote it. Null in one-to-one chats and for my own. */
    val sender: String? = null,
)

/** A group chat. Every message goes to each member separately, end-to-end encrypted. */
@Entity(tableName = "chat_groups")
data class ChatGroup(
    @PrimaryKey val id: String,
    val name: String,
    /** Member uids, comma separated, this user included while a member. */
    val members: String,
    val createdAtMillis: Long,
    /** This user left (or was removed); the old messages stay. */
    @androidx.room.ColumnInfo(defaultValue = "0") val left: Boolean = false,
) {
    fun memberList(): List<String> = members.split(',').filter { it.isNotBlank() }
}

/** One member's copy of a group message on its way: the server knows it by [serverId]. */
@Entity(tableName = "chat_deliveries", indices = [Index("clientId")])
data class ChatDelivery(@PrimaryKey val serverId: String, val clientId: String, val member: String, val status: String)

/**
 * A note: plain text, a to-do list (its items are [NoteItem]s) or a voice note ([voiceFile] in
 * `files/notes`, sealed like record files). [kind] is a [com.lifeos.app.domain.NoteKind] name.
 */
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String = "",
    val body: String = "",
    val voiceFile: String? = null,
    val durationMs: Long? = null,
    val pinned: Boolean = false,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

/** One line of a to-do list. */
@Entity(
    tableName = "note_items",
    foreignKeys = [ForeignKey(Note::class, ["id"], ["noteId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("noteId")],
)
data class NoteItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val text: String,
    val done: Boolean = false,
    val position: Int,
)

/**
 * One line in a profession tool ([tool] is a [com.lifeos.app.domain.ToolKind] name): a patient,
 * a class in the timetable, a pupil, a business follow-up or a work task. Which fields mean what
 * is set by the tool: [group] is a class or project, [date] an ISO date, [time] / [endTime] "HH:mm",
 * [weekday] 1 (Monday) to 7.
 */
@Entity(tableName = "tool_entries", indices = [Index("tool")])
data class ToolEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tool: String,
    val title: String,
    val detail: String = "",
    val phone: String = "",
    val group: String = "",
    val date: String? = null,
    val time: String? = null,
    val endTime: String? = null,
    val weekday: Int? = null,
    val done: Boolean = false,
    val createdAtMillis: Long,
)

/** A pupil marked present or absent on a day (teacher's attendance). */
@Entity(
    tableName = "attendance",
    primaryKeys = ["entryId", "date"],
    foreignKeys = [ForeignKey(ToolEntry::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class Attendance(val entryId: Long, val date: String, val present: Boolean)

/** One question to the assistant and its answer, as shown at the time (so history reads the same later). */
@Entity(tableName = "assistant_turns")
data class AssistantTurn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val atMillis: Long,
    val question: String,
    val answer: String,
    /** The answer's button (e.g. "Open Health"), and where it goes; both empty when there is none. */
    val actionLabel: String = "",
    val actionRoute: String = "",
)

/**
 * A reminder the user set for anything: [startDate] ISO, [time] "HH:mm" (null = all day),
 * [repeat] a [com.lifeos.app.domain.Repeat] name, [untilDate] the last day it repeats (optional).
 */
@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val startDate: String,
    val time: String? = null,
    val repeat: String = "None",
    val untilDate: String? = null,
    val createdAtMillis: Long,
)

/** One day of a reminder marked done. */
@Entity(
    tableName = "reminder_done",
    primaryKeys = ["reminderId", "date"],
    foreignKeys = [ForeignKey(Reminder::class, ["id"], ["reminderId"], onDelete = ForeignKey.CASCADE)],
)
data class ReminderDone(val reminderId: Long, val date: String)
