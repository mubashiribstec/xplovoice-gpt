package com.xplovoice.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "improvement_log")
data class ImprovementLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalCommand: String,
    val issue: String,              // failed | correction | repeated
    val correction: String = "",    // what the owner said to fix it
    val timestampMs: Long = System.currentTimeMillis()
)
