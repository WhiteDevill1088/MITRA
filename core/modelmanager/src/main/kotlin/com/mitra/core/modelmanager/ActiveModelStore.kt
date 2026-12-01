package com.mitra.core.modelmanager

import android.content.Context
import java.io.File

object ActiveModelStore {
    private const val PREFERENCES = "mitra_model_state"
    private const val ACTIVE_MODEL_PATH = "active_model_path"

    fun setActiveModel(context: Context, modelFile: File) {
        val modelsDirectory = File(context.applicationContext.filesDir, "models").canonicalFile
        val canonicalModel = modelFile.canonicalFile
        require(canonicalModel.parentFile == modelsDirectory && canonicalModel.isFile) {
            "The active model must be an installed file in MITRA's private model directory"
        }
        val saved = context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(ACTIVE_MODEL_PATH, canonicalModel.path)
            .commit()
        check(saved) { "Could not save the selected model" }
    }

    fun getActiveModel(context: Context): File? {
        val appContext = context.applicationContext
        val savedPath = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(ACTIVE_MODEL_PATH, null)
            ?: return null
        val modelsDirectory = File(appContext.filesDir, "models").canonicalFile
        val modelFile = File(savedPath).canonicalFile
        if (modelFile.parentFile != modelsDirectory || !modelFile.isFile) {
            appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .remove(ACTIVE_MODEL_PATH)
                .apply()
            return null
        }
        return modelFile
    }
}
