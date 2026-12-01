package com.mitra.core.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentMessages(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveNote(note: PinnedNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreference(preference: UserPreferenceEntity)

    @Query("SELECT * FROM pinned_notes ORDER BY createdAt DESC")
    fun observePinnedNotes(): Flow<List<PinnedNoteEntity>>

    @Query("SELECT * FROM user_preferences WHERE `key` = :key LIMIT 1")
    suspend fun getPreference(key: String): UserPreferenceEntity?

    @Query("DELETE FROM chat_messages")
    suspend fun deleteMessages()

    @Query("DELETE FROM pinned_notes")
    suspend fun deletePinnedNotes()

    @Query("DELETE FROM user_preferences")
    suspend fun deletePreferences()

}
