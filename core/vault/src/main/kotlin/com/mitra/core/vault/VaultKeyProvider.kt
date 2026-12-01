package com.mitra.core.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class VaultKeyProvider(private val context: Context) {
    fun databasePassphrase(): ByteArray {
        synchronized(KEY_LOCK) {
            val preferences = context.getSharedPreferences(KEY_STORE, Context.MODE_PRIVATE)
            val storedCiphertext = preferences.getString(ENCRYPTED_PASSPHRASE, null)
            if (storedCiphertext != null) {
                val parts = storedCiphertext.split(':')
                require(parts.size == 2) { "Encrypted vault key data is invalid" }
                return decrypt(Base64.decode(parts[0], Base64.NO_WRAP), Base64.decode(parts[1], Base64.NO_WRAP))
            }

            val passphrase = ByteArray(PASSPHRASE_BYTES).also(java.security.SecureRandom()::nextBytes)
            val (iv, ciphertext) = encrypt(passphrase)
            val persisted = preferences.edit()
                .putString(
                    ENCRYPTED_PASSPHRASE,
                    "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
                )
                .commit()
            check(persisted) { "Could not persist the encrypted vault key" }
            return passphrase
        }
    }

    private fun encrypt(plainText: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.iv to cipher.doFinal(plainText)
    }

    private fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "mitra_vault_key"
        const val KEY_STORE = "mitra_vault_secrets"
        const val ENCRYPTED_PASSPHRASE = "encrypted_database_passphrase"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val PASSPHRASE_BYTES = 32
        val KEY_LOCK = Any()
    }
}
