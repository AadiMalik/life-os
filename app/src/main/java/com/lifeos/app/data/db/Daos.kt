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

    @Insert
    suspend fun insert(record: MedicalRecord): Long

    @Query("DELETE FROM medical_records WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VitalDao {
    @Query("SELECT * FROM vitals WHERE memberId = :memberId ORDER BY takenAtMillis DESC")
    fun observeForMember(memberId: Long): Flow<List<Vital>>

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
