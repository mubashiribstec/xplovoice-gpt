package com.xplovoice.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "call_records")
data class CallRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactName: String,
    val phoneNumber: String,
    val startTimeMs: Long,
    val durationSeconds: Int,
    val outcome: String,       // completed | missed | failed | user_takeover
    val transcript: String,
    val purpose: String,
    val agentCall: Boolean     // true = AI agent talked; false = normal call
)
