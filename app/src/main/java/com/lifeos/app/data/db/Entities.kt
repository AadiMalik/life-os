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
