package com.xplovoice.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.xplovoice.app.model.*

@Database(
    entities = [
        ScheduledCall::class,
        CallRecord::class,
        MemoryItem::class,
        Skill::class,
        ImprovementLog::class
    ],
    version = 1,
    exportSchema = false
)
abstract class XploDatabase : RoomDatabase() {
    abstract fun scheduledCallDao(): ScheduledCallDao
    abstract fun callRecordDao(): CallRecordDao
    abstract fun memoryDao(): MemoryDao
    abstract fun skillDao(): SkillDao
    abstract fun improvementLogDao(): ImprovementLogDao
}
