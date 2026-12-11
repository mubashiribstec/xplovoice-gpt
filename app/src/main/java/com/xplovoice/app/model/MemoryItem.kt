package com.xplovoice.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single memory the app holds about the owner — preferences, frequent contacts,
 * learned rules, etc.  The owner can see and delete every row.
 */
@Entity(tableName = "memory_items")
data class MemoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,          // e.g. "preferred_contact:Ali" / "owner_site"
    val value: String,        // e.g. "Ali Hassan +92-300-1234567" / "xplosole.com"
    val category: String,     // contact | preference | correction | fact
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)
