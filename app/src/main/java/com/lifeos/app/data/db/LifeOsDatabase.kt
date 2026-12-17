package com.lifeos.app.data.db

import android.content.Context
import android.util.Log
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Version history: 1 = family, medicines, dose logs. 2 = medical records (new table only,
 * so Room's automatic migration is enough). 3 = vitals, 4 = appointments (new tables only). 5 = family birth dates (new nullable column) and vaccine doses. `DatabaseMigrationTest`
 * opens a version-1 database as the latest version.
 */
@Database(
    entities = [FamilyMember::class, Medicine::class, DoseLog::class, MedicalRecord::class, Vital::class, Appointment::class, VaccineDose::class, Asset::class, ThingFile::class, Bill::class, SavedDocument::class, MoneyEntry::class, ChatKeys::class, ChatPreKey::class, ChatSession::class, ChatContact::class, ChatMessage::class, ChatGroup::class, ChatDelivery::class, Note::class, NoteItem::class, ToolEntry::class, Attendance::class, AssistantTurn::class, Reminder::class, ReminderDone::class],
    version = 19,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14), AutoMigration(from = 14, to = 15), AutoMigration(from = 15, to = 16), AutoMigration(from = 16, to = 17), AutoMigration(from = 17, to = 18), AutoMigration(from = 18, to = 19)],
)
abstract class LifeOsDatabase : RoomDatabase() {
    abstract fun familyDao(): FamilyDao
    abstract fun medicineDao(): MedicineDao
    abstract fun recordDao(): RecordDao
    abstract fun vitalDao(): VitalDao
    abstract fun appointmentDao(): AppointmentDao
    abstract fun vaccineDao(): VaccineDao
    abstract fun assetDao(): AssetDao
    abstract fun thingFileDao(): ThingFileDao
    abstract fun billDao(): BillDao
    abstract fun documentDao(): DocumentDao
    abstract fun moneyDao(): MoneyDao
    abstract fun chatDao(): ChatDao
    abstract fun noteDao(): NoteDao
    abstract fun toolDao(): ToolDao
    abstract fun assistantDao(): AssistantDao
    abstract fun reminderDao(): ReminderDao

    companion object {
        const val NAME = "lifeos.db"
        private const val TAG = "LifeOsDatabase"

        /** Plain SQLite: unit tests on the JVM, where SQLCipher's native library cannot load. */
        fun createPlain(context: Context): LifeOsDatabase =
            Room.databaseBuilder(context, LifeOsDatabase::class.java, NAME).build()

        /**
         * The app's database, encrypted with SQLCipher. Returns the database and whether it is
         * encrypted: if this phone cannot use SQLCipher or the Keystore, the app still works
         * (unencrypted) rather than failing to open, and Settings shows a warning.
         */
        fun create(context: Context): Pair<LifeOsDatabase, Boolean> {
            val passphrase = runCatching {
                System.loadLibrary("sqlcipher")
                DatabaseKey.passphrase(context).also { encryptIfPlain(context.getDatabasePath(NAME), it) }
            }.onFailure { Log.e(TAG, "Database encryption unavailable", it) }.getOrNull()
            if (passphrase == null) {
                // An encrypted file we can no longer open (lost key) would crash plain SQLite:
                // keep it aside instead of deleting it, and start a fresh database.
                val file = context.getDatabasePath(NAME)
                if (file.exists() && !isPlainSqlite(file)) {
                    file.renameTo(File(file.parentFile, "$NAME.unreadable-${System.currentTimeMillis()}"))
                }
                return createPlain(context) to false
            }
            val db = Room.databaseBuilder(context, LifeOsDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase.toByteArray()))
                .build()
            return db to true
        }

        /** One-time upgrade: an older install's plain database is copied into an encrypted one. */
        private fun encryptIfPlain(file: File, passphrase: String) {
            if (!file.exists() || !isPlainSqlite(file)) return
            val tmp = File(file.parentFile, "$NAME.encrypting")
            tmp.delete()
            val plain = SQLiteDatabase.openDatabase(file.path, "", null, SQLiteDatabase.OPEN_READWRITE, null, null)
            try {
                val version = plain.version
                plain.execSQL("ATTACH DATABASE '${tmp.path}' AS encrypted KEY '$passphrase'")
                plain.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { it.moveToFirst() }
                plain.execSQL("PRAGMA encrypted.user_version = $version")
                plain.execSQL("DETACH DATABASE encrypted")
            } finally {
                plain.close()
            }
            listOf("-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
            check(tmp.renameTo(file)) { "Could not replace the database" }
        }

        private fun isPlainSqlite(file: File): Boolean {
            val header = ByteArray(16)
            val read = file.inputStream().use { it.read(header) }
            return read == 16 && String(header, Charsets.US_ASCII) == "SQLite format 3\u0000"
        }
    }
}
