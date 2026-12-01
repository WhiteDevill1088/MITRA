package com.mitra.feature.onboarding

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mitra.core.modelmanager.DeviceProfiler
import com.mitra.core.modelmanager.LocalModelImporter
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@Composable
fun ModelSetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = remember(context) { DeviceProfiler.profile(context) }
    var status by remember { mutableStateOf<String?>(null) }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                status = "Importing model..."
                status = try {
                    val imported = LocalModelImporter.importModel(
                        context = context,
                        uri = uri,
                        displayName = displayName(context, uri)
                    )
                    "Imported ${imported.file.name} (SHA-256 ${imported.sha256})"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    "Import failed: ${error.message ?: "unknown error"}"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Model setup", style = MaterialTheme.typography.headlineMedium)
        Text("Device RAM: ${formatBytes(profile.totalRamBytes)}")
        Text("Available storage: ${formatBytes(profile.availableStorageBytes)}")
        Text("Suggested tier: ${profile.recommendedTier?.label ?: "No supported tier detected"}")
        Text(
            "Choose a local GGUF model. Imports are copied into private app storage; a compatible inference runtime is required to use it."
        )
        Button(
            onClick = { modelPicker.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Import a GGUF model")
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onBack) { Text("Back to chat") }
        }
    }
}

private fun displayName(context: Context, uri: Uri): String {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            cursor.getString(0)?.let { return it }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "imported-model.gguf"
}

private fun formatBytes(bytes: Long): String {
    val gibibytes = bytes.toDouble() / (1L shl 30)
    return "%.1f GiB".format(gibibytes)
}
