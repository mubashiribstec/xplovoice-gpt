package com.xplovoice.app.data.local

import androidx.room.*
import com.xplovoice.app.model.ScheduledCall
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduledCallDao {

    @Query("SELECT * FROM scheduled_calls WHERE status IN ('pending', 'needs_action', 'missed') ORDER BY scheduledTimeMs ASC")
    fun getPendingCalls(): Flow<List<ScheduledCall>>

    @Query("SELECT * FROM scheduled_calls WHERE status = 'pending' ORDER BY scheduledTimeMs ASC")
    fun getCallsNeedingAlarmRestore(): Flow<List<ScheduledCall>>

    @Query("SELECT * FROM scheduled_calls ORDER BY scheduledTimeMs DESC")
    fun getAllCalls(): Flow<List<ScheduledCall>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(call: ScheduledCall): Long

    @Update
    suspend fun update(call: ScheduledCall)

    @Query("UPDATE scheduled_calls SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Delete
    suspend fun delete(call: ScheduledCall)

    @Query("SELECT * FROM scheduled_calls WHERE id = :id")
    suspend fun getById(id: Long): ScheduledCall?
}
