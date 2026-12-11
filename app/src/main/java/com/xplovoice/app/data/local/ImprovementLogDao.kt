package com.xplovoice.app.data.local

import androidx.room.*
import com.xplovoice.app.model.ImprovementLog
import kotlinx.coroutines.flow.Flow

@Dao
interface ImprovementLogDao {

    @Query("SELECT * FROM improvement_log ORDER BY timestampMs DESC")
    fun getAll(): Flow<List<ImprovementLog>>

    @Insert
    suspend fun insert(log: ImprovementLog)

    @Delete
    suspend fun delete(log: ImprovementLog)
}
