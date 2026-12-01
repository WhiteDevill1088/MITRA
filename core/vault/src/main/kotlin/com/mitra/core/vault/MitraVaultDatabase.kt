package com.mitra.core.vault

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

@Database(
    entities = [ChatMessageEntity::class, PinnedNoteEntity::class, UserPreferenceEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MitraVaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        @Volatile
        private var instance: MitraVaultDatabase? = null

        fun getInstance(context: Context): MitraVaultDatabase =
            instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }

        private fun buildDatabase(context: Context): MitraVaultDatabase {
            SQLiteDatabase.loadLibs(context)
            val passphrase = VaultKeyProvider(context).databasePassphrase()
            return Room.databaseBuilder(context, MitraVaultDatabase::class.java, "mitra_vault.db")
                .openHelperFactory(SupportFactory(passphrase, null, true))
                .build()
        }
    }
}
