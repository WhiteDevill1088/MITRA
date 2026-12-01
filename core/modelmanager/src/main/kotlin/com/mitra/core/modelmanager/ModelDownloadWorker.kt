package com.mitra.core.modelmanager

import android.content.Context
import android.net.ConnectivityManager
import android.os.StatFs
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class ModelDownloadWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelId = inputData.getString(KEY_MODEL_ID)
        val url = inputData.getString(KEY_URL)
        val expectedSha256 = inputData.getString(KEY_SHA256)
        val expectedSize = inputData.getLong(KEY_EXPECTED_SIZE, -1L)
        if (
            modelId == null ||
            !MODEL_ID_PATTERN.matches(modelId) ||
            url == null ||
            url.toHttpUrlOrNull()?.isHttps != true ||
            expectedSha256 == null ||
            !SHA256_PATTERN.matches(expectedSha256) ||
            expectedSize !in 1..MAX_MODEL_SIZE_BYTES
        ) {
            return@withContext failure("Invalid model download request")
        }
        val connectivityManager =
            applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (connectivityManager.isActiveNetworkMetered) {
            return@withContext Result.retry()
        }

        val modelDirectory = File(applicationContext.filesDir, "models")
        if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
            return@withContext failure("Could not create the model directory")
        }
        if (StatFs(modelDirectory.absolutePath).availableBytes < expectedSize) {
            return@withContext failure("Not enough free storage for this model")
        }
        val destination = File(modelDirectory, "$modelId.gguf")
        val temporary = File(modelDirectory, ".$modelId-${id}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var downloadedBytes = 0L

        try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.request.url.isHttps) {
                    return@withContext failure("Model download redirects must remain on HTTPS")
                }
                if (!response.isSuccessful) {
                    if (response.code in 500..599) return@withContext Result.retry()
                    return@withContext failure("Model server returned HTTP ${response.code}")
                }
                val body = response.body ?: return@withContext failure("Model download was empty")
                if (body.contentLength() > expectedSize) {
                    return@withContext failure("Downloaded model exceeds the expected size")
                }

                body.byteStream().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var bytesSinceProgress = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloadedBytes += count
                            if (downloadedBytes > expectedSize) {
                                return@withContext failure("Downloaded model exceeds the expected size")
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            bytesSinceProgress += count
                            if (bytesSinceProgress >= PROGRESS_INTERVAL_BYTES) {
                                setProgress(workDataOf(KEY_DOWNLOADED_BYTES to downloadedBytes))
                                bytesSinceProgress = 0
                            }
                        }
                    }
                }
            }

            if (downloadedBytes != expectedSize) {
                return@withContext failure("Downloaded model size does not match the registry")
            }
            val actualSha256 = digest.digest().toHexString()
            if (!MessageDigest.isEqual(
                    actualSha256.toByteArray(Charsets.US_ASCII),
                    expectedSha256.lowercase().toByteArray(Charsets.US_ASCII)
                )
            ) {
                return@withContext failure("Model SHA-256 verification failed")
            }
            if (destination.exists() && !destination.delete()) {
                return@withContext failure("Could not replace the previous model file")
            }
            if (!temporary.renameTo(destination)) {
                return@withContext failure("Could not finalize the downloaded model")
            }
            ActiveModelStore.setActiveModel(applicationContext, destination)
            Result.success(workDataOf(KEY_MODEL_PATH to destination.absolutePath))
        } catch (error: IOException) {
            if (runAttemptCount < MAX_RETRIES) Result.retry()
            else failure(error.message ?: "Model download failed")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun failure(message: String): Result =
        Result.failure(Data.Builder().putString(KEY_ERROR, message).build())

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { byte -> "%02x".format(byte) }

    companion object {
        const val KEY_MODEL_ID = "modelId"
        const val KEY_URL = "url"
        const val KEY_SHA256 = "sha256"
        const val KEY_EXPECTED_SIZE = "expectedSize"
        const val KEY_DOWNLOADED_BYTES = "downloadedBytes"
        const val KEY_MODEL_PATH = "modelPath"
        const val KEY_ERROR = "error"
        const val MAX_MODEL_SIZE_BYTES = 16L * 1024 * 1024 * 1024

        private const val MAX_RETRIES = 3
        private const val PROGRESS_INTERVAL_BYTES = 8L * 1024 * 1024
        private val MODEL_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,80}")
        private val SHA256_PATTERN = Regex("[A-Fa-f0-9]{64}")
        private val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.MINUTES)
            .callTimeout(12, TimeUnit.HOURS)
            .build()
    }
}
