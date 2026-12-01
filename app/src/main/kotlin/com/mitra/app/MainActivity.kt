package com.mitra.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mitra.feature.chat.MitraScreen
import com.mitra.feature.chat.MitraViewModel
import com.mitra.feature.onboarding.ModelSetupScreen
import com.mitra.feature.settings.SettingsScreen

class MainActivity : ComponentActivity() {
    private var sharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedText = extractSharedText(intent)
        enableEdgeToEdge()
        setContent {
            var showModelSetup by rememberSaveable {
                mutableStateOf(!getPreferences(MODE_PRIVATE).getBoolean(KEY_SETUP_COMPLETE, false))
            }
            var showSettings by rememberSaveable { mutableStateOf(false) }
            var returnToSettings by rememberSaveable { mutableStateOf(false) }
            val chatViewModel: MitraViewModel = viewModel()
            MaterialTheme {
                Surface {
                    if (showModelSetup) {
                        ModelSetupScreen(
                            onBack = {
                                chatViewModel.refreshModel()
                                showModelSetup = false
                                if (returnToSettings) {
                                    showSettings = true
                                    returnToSettings = false
                                } else {
                                    getPreferences(MODE_PRIVATE).edit()
                                        .putBoolean(KEY_SETUP_COMPLETE, true)
                                        .apply()
                                }
                            }
                        )
                    } else if (showSettings) {
                        SettingsScreen(
                            onBack = { showSettings = false },
                            onOpenModelSetup = {
                                returnToSettings = true
                                showSettings = false
                                showModelSetup = true
                            }
                        )
                    } else {
                        MitraScreen(
                            viewModel = chatViewModel,
                            sharedText = sharedText,
                            onOpenSettings = { showSettings = true }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedText = extractSharedText(intent)
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return null
        return intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
    }

    private companion object {
        const val KEY_SETUP_COMPLETE = "setup_complete"
    }
}
