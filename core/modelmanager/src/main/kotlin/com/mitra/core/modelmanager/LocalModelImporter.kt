package com.mitra.core.modelmanager

import android.content.Context
import android.net.Uri
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

data class ImportedModel(val file: File, val sha256: String)

object LocalModelImporter {
    suspend fun importModel(context: Context, uri: Uri, displayName: String): ImportedModel =
        withContext(Dispatchers.IO) {
            val safeName = displayName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(100)
            require(safeName.endsWith(".gguf", ignoreCase = true)) {
                "Choose a GGUF model file"
            }

            val directory = File(context.filesDir, "models")
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Could not create the model directory")
            }
            val temporary = File(directory, ".$safeName.part")
            val destination = File(directory, safeName)
            val digest = MessageDigest.getInstance("SHA-256")
            var sizeBytes = 0L
            val availableBytes = StatFs(directory.absolutePath).availableBytes
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open the selected model file")
                input.use { source ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            sizeBytes += count
                            if (sizeBytes > MAX_IMPORT_SIZE_BYTES || sizeBytes > availableBytes) {
                                throw IOException("Model file exceeds available storage")
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (sizeBytes == 0L) throw IOException("Selected model file is empty")
                if (destination.exists() && !destination.delete()) {
                    throw IOException("Could not replace the previous model file")
                }
                if (!temporary.renameTo(destination)) {
                    throw IOException("Could not finalize the imported model")
                }
                ActiveModelStore.setActiveModel(context, destination)
                ImportedModel(destination, digest.digest().toHexString())
            } finally {
                if (temporary.exists()) temporary.delete()
            }
        }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { byte -> "%02x".format(byte) }

    private const val MAX_IMPORT_SIZE_BYTES = 16L * 1024 * 1024 * 1024
}
