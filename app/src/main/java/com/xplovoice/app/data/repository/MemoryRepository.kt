package com.xplovoice.app.data.repository

import com.xplovoice.app.data.local.ImprovementLogDao
import com.xplovoice.app.data.local.MemoryDao
import com.xplovoice.app.model.ImprovementLog
import com.xplovoice.app.model.MemoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao,
    private val logDao: ImprovementLogDao
) {
    fun getAllMemories(): Flow<List<MemoryItem>> =
        memoryDao.getAll().map { items -> items.filterNot { it.category == "correction" } }

    fun getCorrections(): Flow<List<MemoryItem>> = memoryDao.getByCategory("correction")

    fun getImprovementLog(): Flow<List<ImprovementLog>> = logDao.getAll()

    suspend fun remember(key: String, value: String, category: String = "fact") {
        val safeKey = key.trim().take(MAX_FIELD_LENGTH)
        val safeValue = value.trim().take(MAX_FIELD_LENGTH)
        require(safeKey.isNotBlank() && safeValue.isNotBlank()) { "A memory needs a name and a value." }
        val storageKey = if (category == "fact") "fact:${safeKey.lowercase(Locale.ROOT)}" else safeKey
        val existing = memoryDao.getByKey(storageKey)
        if (existing != null) {
            memoryDao.upsertValue(storageKey, safeValue)
        } else {
            memoryDao.insert(MemoryItem(key = storageKey, value = safeValue, category = category))
        }
    }

    suspend fun storeCorrection(original: String, correction: String) {
        val incorrect = original.trim().take(MAX_FIELD_LENGTH)
        val correct = correction.trim().take(MAX_FIELD_LENGTH)
        require(incorrect.isNotBlank() && correct.isNotBlank()) {
            "A correction needs both the original and corrected phrase."
        }
        require(!incorrect.equals(correct, ignoreCase = true)) { "The phrases are already the same." }
        val key = "correction:${incorrect.lowercase(Locale.ROOT)}"
        if (memoryDao.getByKey(key) != null) memoryDao.upsertValue(key, correct)
        else memoryDao.insert(MemoryItem(key = key, value = correct, category = "correction"))
        logDao.insert(
            ImprovementLog(
                originalCommand = incorrect,
                issue = "correction",
                correction = correct
            )
        )
    }

    /** Replace only exact, previously taught phrases before a transcript is sent for understanding. */
    suspend fun applyCorrections(command: String): String {
        if (Regex("^(?:remember\\b|when\\s+i\\s+say\\b|i\\s+mean\\b|i\\s+meant\\b|no[, ]+i\\s+meant\\b)", RegexOption.IGNORE_CASE)
                .containsMatchIn(command.trim())) return command
        var corrected = command
        val rules = memoryDao.getByCategoryOnce("correction")
            .sortedByDescending { it.key.removePrefix("correction:").length }
        for (rule in rules) {
            val incorrect = rule.key.removePrefix("correction:").trim()
            if (incorrect.isBlank() || rule.value.isBlank()) continue
            val pattern = Regex(
                "(?<![\\p{L}\\p{N}])${Regex.escape(incorrect)}(?![\\p{L}\\p{N}])",
                RegexOption.IGNORE_CASE
            )
            corrected = pattern.replace(corrected) { rule.value }
        }
        return corrected
    }

    suspend fun logFailure(command: String, issue: String) {
        logDao.insert(ImprovementLog(originalCommand = command, issue = issue))
    }

    suspend fun deleteMemory(item: MemoryItem) = memoryDao.delete(item)
    private companion object {
        const val MAX_FIELD_LENGTH = 120
    }
}

