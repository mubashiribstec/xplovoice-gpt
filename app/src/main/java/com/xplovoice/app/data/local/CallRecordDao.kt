package com.xplovoice.app.data.local

import androidx.room.*
import com.xplovoice.app.model.CallRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface CallRecordDao {

    @Query("SELECT * FROM call_records ORDER BY startTimeMs DESC")
    fun getAllRecords(): Flow<List<CallRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: CallRecord): Long

    @Delete
    suspend fun delete(record: CallRecord)
}
