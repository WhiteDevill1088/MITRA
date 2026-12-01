package com.mitra.core.vault

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pinned_notes")
data class PinnedNoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    val createdAt: Long
)
