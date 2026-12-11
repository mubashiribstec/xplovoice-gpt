package com.xplovoice.app.data.repository

import com.xplovoice.app.data.local.ImprovementLogDao
import com.xplovoice.app.data.local.MemoryDao
import com.xplovoice.app.model.ImprovementLog
import com.xplovoice.app.model.MemoryItem
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao,
    private val logDao: ImprovementLogDao
) {
    fun getAllMemories(): Flow<List<MemoryItem>> = memoryDao.getAll()

    fun getCorrections(): Flow<List<MemoryItem>> = memoryDao.getByCategory("correction")

    fun getImprovementLog(): Flow<List<ImprovementLog>> = logDao.getAll()

    suspend fun remember(key: String, value: String, category: String = "fact") {
        val existing = memoryDao.getByKey(key)
        if (existing != null) {
            memoryDao.upsertValue(key, value)
        } else {
            memoryDao.insert(MemoryItem(key = key, value = value, category = category))
        }
    }

    suspend fun recall(key: String): String? = memoryDao.getByKey(key)?.value

    suspend fun storeCorrection(original: String, correction: String) {
        val key = "correction:${original.lowercase().take(60)}"
        memoryDao.insert(
            MemoryItem(key = key, value = correction, category = "correction")
        )
        logDao.insert(
            ImprovementLog(
                originalCommand = original,
                issue = "correction",
                correction = correction
            )
        )
    }

    suspend fun logFailure(command: String, issue: String) {
        logDao.insert(ImprovementLog(originalCommand = command, issue = issue))
    }

    suspend fun deleteMemory(item: MemoryItem) = memoryDao.delete(item)
    suspend fun deleteMemoryById(id: Long) = memoryDao.deleteById(id)
}
