package com.mitra.core.modelmanager

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.UUID

object ModelDownloadManager {
    fun enqueue(context: Context, model: DownloadableModel): UUID {
        ModelRegistry.validate(model)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                Data.Builder()
                    .putString(ModelDownloadWorker.KEY_MODEL_ID, model.id)
                    .putString(ModelDownloadWorker.KEY_URL, model.downloadUrl)
                    .putString(ModelDownloadWorker.KEY_SHA256, model.sha256.lowercase())
                    .putLong(ModelDownloadWorker.KEY_EXPECTED_SIZE, model.expectedSizeBytes)
                    .build()
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "mitra-model-${model.id}",
            ExistingWorkPolicy.KEEP,
            request
        )
        return request.id
    }
}
