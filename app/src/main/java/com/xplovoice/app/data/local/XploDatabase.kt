package com.xplovoice.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.xplovoice.app.model.CallRecord
import com.xplovoice.app.model.ImprovementLog
import com.xplovoice.app.model.MemoryItem
import com.xplovoice.app.model.ScheduledCall

@Database(
    entities = [
        ScheduledCall::class,
        CallRecord::class,
        MemoryItem::class,
        ImprovementLog::class
    ],
    version = 2,
    exportSchema = false
)
abstract class XploDatabase : RoomDatabase() {
    abstract fun scheduledCallDao(): ScheduledCallDao
    abstract fun callRecordDao(): CallRecordDao
    abstract fun memoryDao(): MemoryDao
    abstract fun improvementLogDao(): ImprovementLogDao

    companion object {
        /** Remove the unused skills table while preserving the user's existing call and memory data. */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("DROP TABLE IF EXISTS skills")
            }
        }
    }
}

