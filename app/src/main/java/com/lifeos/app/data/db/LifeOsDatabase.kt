package com.lifeos.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [FamilyMember::class, Medicine::class, DoseLog::class], version = 1, exportSchema = true)
abstract class LifeOsDatabase : RoomDatabase() {
    abstract fun familyDao(): FamilyDao
    abstract fun medicineDao(): MedicineDao

    companion object {
        fun create(context: Context): LifeOsDatabase =
            Room.databaseBuilder(context, LifeOsDatabase::class.java, "lifeos.db").build()
    }
}
