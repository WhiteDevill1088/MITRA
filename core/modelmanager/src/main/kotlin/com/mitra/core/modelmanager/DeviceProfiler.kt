package com.mitra.core.modelmanager

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs

enum class ModelTier(val label: String) {
    ENTRY("1B–2B (4-bit)"),
    MID_RANGE("3B–4B (4-bit)")
}

data class DeviceProfile(
    val totalRamBytes: Long,
    val availableStorageBytes: Long,
    val recommendedTier: ModelTier?
)

object DeviceProfiler {
    private const val GIB = 1L shl 30

    fun profile(context: Context): DeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        val availableStorage = StatFs(context.filesDir.absolutePath).availableBytes
        val recommendedTier = when {
            memoryInfo.totalMem >= 8 * GIB && availableStorage >= 5 * GIB -> ModelTier.MID_RANGE
            memoryInfo.totalMem >= 4 * GIB && availableStorage >= 2 * GIB -> ModelTier.ENTRY
            else -> null
        }
        return DeviceProfile(memoryInfo.totalMem, availableStorage, recommendedTier)
    }
}
