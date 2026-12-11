package com.xplovoice.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scheduled_calls")
data class ScheduledCall(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactName: String,
    val phoneNumber: String,
    val scheduledTimeMs: Long,
    val purpose: String,
    val alarmId: Int,
    val confirmed: Boolean = false,
    val status: String = "pending"   // pending | fired | missed | cancelled
)
