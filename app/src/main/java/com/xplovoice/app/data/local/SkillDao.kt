package com.xplovoice.app.data.local

import androidx.room.*
import com.xplovoice.app.model.Skill
import kotlinx.coroutines.flow.Flow

@Dao
interface SkillDao {

    @Query("SELECT * FROM skills ORDER BY name ASC")
    fun getAll(): Flow<List<Skill>>

    @Query("SELECT * FROM skills WHERE triggerPhrase LIKE '%' || :phrase || '%' LIMIT 1")
    suspend fun findByTrigger(phrase: String): Skill?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(skill: Skill): Long

    @Delete
    suspend fun delete(skill: Skill)
}
