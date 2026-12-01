package com.mitra.core.modelmanager

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class DownloadableModel(
    val id: String,
    val displayName: String,
    val tier: ModelTier,
    val downloadUrl: String,
    val sha256: String,
    val expectedSizeBytes: Long
)

object ModelRegistry {
    private val idPattern = Regex("[A-Za-z0-9._-]{1,80}")
    private val sha256Pattern = Regex("[A-Fa-f0-9]{64}")

    fun validate(model: DownloadableModel) {
        require(idPattern.matches(model.id)) { "Model ID contains unsupported characters" }
        require(model.downloadUrl.toHttpUrlOrNull()?.isHttps == true) {
            "Model downloads require a valid HTTPS URL"
        }
        require(sha256Pattern.matches(model.sha256)) { "Model SHA-256 must contain 64 hexadecimal characters" }
        require(model.expectedSizeBytes in 1..ModelDownloadWorker.MAX_MODEL_SIZE_BYTES) {
            "Model size is outside the supported range"
        }
    }
}
