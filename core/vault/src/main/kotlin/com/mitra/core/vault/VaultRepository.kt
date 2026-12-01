package com.mitra.core.vault

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

class VaultRepository(private val database: MitraVaultDatabase) {
    private val dao = database.vaultDao()
    val messages: Flow<List<ChatMessageEntity>> = dao.observeMessages()

    suspend fun getRecentMessages(limit: Int = 32): List<ChatMessageEntity> =
        dao.getRecentMessages(limit).asReversed()

    suspend fun saveMessage(message: ChatMessageEntity) {
        dao.saveMessage(message)
    }

    suspend fun wipeAll() {
        database.withTransaction {
            dao.deleteMessages()
            dao.deletePinnedNotes()
            dao.deletePreferences()
        }
    }
}
