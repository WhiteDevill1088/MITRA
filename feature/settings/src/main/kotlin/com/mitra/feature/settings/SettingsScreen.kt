package com.mitra.feature.settings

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
import com.mitra.core.vault.MitraVaultDatabase
import com.mitra.core.vault.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenModelSetup: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile = remember(context) { DeviceProfiler.profile(context) }
    val repository = remember(context) {
        VaultRepository(MitraVaultDatabase.getInstance(context))
    }
    var status by remember { mutableStateOf<String?>(null) }
    var isWiping by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Text("Device RAM: ${formatBytes(profile.totalRamBytes)}")
        Text("Free storage: ${formatBytes(profile.availableStorageBytes)}")
        Text("Recommended model tier: ${profile.recommendedTier?.label ?: "Not available"}")
        Button(onClick = onOpenModelSetup, modifier = Modifier.fillMaxWidth()) {
            Text("Manage local model")
        }
        Button(
            onClick = {
                scope.launch {
                    isWiping = true
                    try {
                        repository.wipeAll()
                        status = "Chat history, notes, and preferences were deleted. Installed models remain."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        status = "Wipe failed: ${error.message ?: "unknown error"}"
                    } finally {
                        isWiping = false
                    }
                }
            },
            enabled = !isWiping,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isWiping) "Wiping..." else "Wipe vault data")
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onBack) { Text("Back to chat") }
        }
    }
}

private fun formatBytes(bytes: Long): String =
    "%.1f GiB".format(bytes.toDouble() / (1L shl 30))
