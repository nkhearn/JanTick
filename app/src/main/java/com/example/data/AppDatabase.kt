package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SchoolProfileEntity::class,
        ChecklistTemplateEntity::class,
        MaintenanceRunEntity::class,
        MaintenanceRunItemEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun schoolProfileDao(): SchoolProfileDao
    abstract fun checklistTemplateDao(): ChecklistTemplateDao
    abstract fun maintenanceRunDao(): MaintenanceRunDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE maintenance_run_items ADD COLUMN tickedAtMillis INTEGER")
                val cursor = db.query(
                    "SELECT COUNT(*) FROM checklist_templates WHERE frequency = ?",
                    arrayOf(ChecklistFrequency.YEARLY.name)
                )
                val yearlyCount = cursor.use {
                    if (it.moveToFirst()) it.getInt(0) else 0
                }
                if (yearlyCount == 0) {
                    DefaultSchoolTemplates.tasksFor(ChecklistFrequency.YEARLY).forEachIndexed { index, task ->
                        db.execSQL(
                            "INSERT INTO checklist_templates (frequency, zone, title, sortOrder) VALUES (?, ?, ?, ?)",
                            arrayOf<Any>(ChecklistFrequency.YEARLY.name, task.zone, task.title, index)
                        )
                    }
                }
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "custodian_check.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
