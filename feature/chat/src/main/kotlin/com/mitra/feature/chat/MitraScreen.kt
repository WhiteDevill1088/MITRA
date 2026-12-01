package com.mitra.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mitra.core.orchestration.AssistantTask
import com.mitra.core.vault.ChatMessageEntity

@Composable
fun MitraScreen(
    viewModel: MitraViewModel,
    sharedText: String? = null,
    onOpenSettings: () -> Unit
) {
    val messages by viewModel.messages.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val modelStatus by viewModel.modelStatus.collectAsState()
    val isModelReady by viewModel.isModelReady.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val voiceStatus by viewModel.voiceStatus.collectAsState()
    val context = LocalContext.current
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startVoiceCapture()
    }
    var draft by remember(sharedText) { mutableStateOf(sharedText.orEmpty()) }
    var selectedTask by remember { mutableStateOf<AssistantTask?>(null) }
    val messageListState = rememberLazyListState()
    val taskPrefix = Regex(
        "^(summarize|proofread|draft a reply(?: to)?|simplify):\\s*",
        RegexOption.IGNORE_CASE
    )

    LaunchedEffect(sharedText) {
        selectedTask = null
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            messageListState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F5F0))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("MITRA", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Your private assistant", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF68665F))
            }
            Text(
                text = "OFFLINE INFERENCE",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF356B53),
                modifier = Modifier
                    .background(Color(0xFFE2EFE5), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onOpenSettings) {
                Text("Settings")
            }
        }
        Text(
            text = modelStatus,
            style = MaterialTheme.typography.bodySmall,
            color = if (isModelReady) Color(0xFF356B53) else Color(0xFF68665F)
        )
        Text(
            text = voiceStatus,
            style = MaterialTheme.typography.bodySmall,
            color = if (isRecording) Color(0xFF9A4D4D) else Color(0xFF68665F)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Summarize" to AssistantTask.SUMMARIZE,
                "Proofread" to AssistantTask.PROOFREAD,
                "Draft reply" to AssistantTask.DRAFT_REPLY,
                "Simplify" to AssistantTask.SIMPLIFY
            ).forEach { (label, task) ->
                FilterChip(
                    selected = selectedTask == task,
                    onClick = {
                        val body = draft.trim().replace(taskPrefix, "")
                        val prefix = when (task) {
                            AssistantTask.SUMMARIZE -> "Summarize: "
                            AssistantTask.PROOFREAD -> "Proofread: "
                            AssistantTask.DRAFT_REPLY -> "Draft a reply to: "
                            AssistantTask.SIMPLIFY -> "Simplify: "
                            AssistantTask.GENERAL -> ""
                        }
                        draft = prefix + body
                        selectedTask = task
                    },
                    label = { Text(label) }
                )
            }
        }

        if (messages.isEmpty()) {
            WelcomePanel(modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                state = messageListState,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                reverseLayout = false
            ) {
                items(messages, key = ChatMessageEntity::id) { message ->
                    MessageBubble(message)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(22.dp))
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (isRecording) {
                        viewModel.stopVoiceCapture()
                    } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        viewModel.startVoiceCapture()
                    } else {
                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !isGenerating
            ) {
                Text(if (isRecording) "Stop" else "Mic")
            }
            BasicTextField(
                value = draft,
                onValueChange = {
                    draft = it
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(0xFF24251F)),
                decorationBox = { innerTextField ->
                    if (draft.isEmpty()) {
                        Text("Ask MITRA anything...", color = Color(0xFF89877F))
                    }
                    innerTextField()
                }
            )
            Button(
                onClick = {
                    viewModel.send(draft, selectedTask)
                    draft = ""
                    selectedTask = null
                },
                enabled = draft.isNotBlank() && !isGenerating && isModelReady
            ) {
                Text(if (isGenerating) "..." else "Send")
            }
        }
    }
}

@Composable
private fun WelcomePanel(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center
    ) {
        Text("A little help, kept local.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Your conversations stay on this device. Choose a task to get started.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color(0xFF68665F),
            modifier = Modifier.padding(top = 8.dp, bottom = 22.dp)
        )
        Text(
            "Select a compatible GGUF model in Settings to begin offline chat.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF77756D)
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessageEntity) {
    val isUser = message.role == "User"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.88f),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) Color(0xFFE5EEE6) else Color.White
            ),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(message.role, style = MaterialTheme.typography.labelMedium, color = Color(0xFF68665F))
                Text(message.content, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}
