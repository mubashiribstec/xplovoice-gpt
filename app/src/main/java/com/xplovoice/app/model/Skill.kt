package com.xplovoice.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "skills")
data class Skill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val triggerPhrase: String,       // the owner says this to run the skill
    val stepsJson: String,           // JSON array of step strings
    val createdAtMs: Long = System.currentTimeMillis()
)
