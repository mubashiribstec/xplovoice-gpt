package com.xplovoice.app.data.local

import androidx.room.*
import com.xplovoice.app.model.MemoryItem
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Query("SELECT * FROM memory_items ORDER BY updatedAtMs DESC")
    fun getAll(): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memory_items WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: String): MemoryItem?

    @Query("SELECT * FROM memory_items WHERE category = :category ORDER BY updatedAtMs DESC")
    fun getByCategory(category: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memory_items WHERE category = :category ORDER BY updatedAtMs DESC")
    suspend fun getByCategoryOnce(category: String): List<MemoryItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MemoryItem): Long

    @Query("UPDATE memory_items SET value = :value, updatedAtMs = :now WHERE `key` = :key")
    suspend fun upsertValue(key: String, value: String, now: Long = System.currentTimeMillis())

    @Delete
    suspend fun delete(item: MemoryItem)

}

