package com.mitra.feature.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mitra.core.inference.LlamaCppEngine
import com.mitra.core.modelmanager.ActiveModelStore
import com.mitra.core.orchestration.AssistantTask
import com.mitra.core.orchestration.LocalOrchestrator
import com.mitra.core.speech.PushToTalkRecorder
import com.mitra.core.vault.ChatMessageEntity
import com.mitra.core.vault.MitraVaultDatabase
import com.mitra.core.vault.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MitraViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = VaultRepository(MitraVaultDatabase.getInstance(application))
    private val pushToTalkRecorder = PushToTalkRecorder(application)
    private var voiceCaptureJob: Job? = null
    private var engine: LlamaCppEngine? = null
    private var loadedModelFingerprint: String? = null
    private var modelLoadJob: Job? = null
    private var refreshVersion = 0

    private val _modelStatus = MutableStateFlow("Checking for an installed model...")
    val modelStatus = _modelStatus.asStateFlow()

    private val _isModelReady = MutableStateFlow(false)
    val isModelReady = _isModelReady.asStateFlow()

    val messages = repository.messages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating = _isGenerating.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording = _isRecording.asStateFlow()

    private val _voiceStatus = MutableStateFlow("Push-to-talk is offline")
    val voiceStatus = _voiceStatus.asStateFlow()

    init {
        refreshModel()
    }

    fun refreshModel() {
        refreshVersion++
        if (modelLoadJob?.isActive == true) return

        modelLoadJob = viewModelScope.launch {
            var version: Int
            do {
                version = refreshVersion
                loadActiveModel()
            } while (version != refreshVersion)
        }
    }

    private suspend fun loadActiveModel() {
        try {
            val model = withContext(Dispatchers.IO) {
                ActiveModelStore.getActiveModel(getApplication<Application>())
            }
            if (model == null) {
                engine?.close()
                engine = null
                loadedModelFingerprint = null
                _isModelReady.value = false
                _modelStatus.value = "No local model selected. Add a GGUF model in Settings."
                return
            }

            val fingerprint = "${model.canonicalPath}:${model.length()}:${model.lastModified()}"
            if (engine != null && loadedModelFingerprint == fingerprint) {
                _isModelReady.value = true
                _modelStatus.value = "Ready: ${model.name}"
                return
            }

            _isModelReady.value = false
            _modelStatus.value = "Loading ${model.name}..."
            engine?.close()
            engine = null
            loadedModelFingerprint = null
            val loadedEngine = LlamaCppEngine.load(model.absolutePath)
            engine = loadedEngine
            loadedModelFingerprint = fingerprint
            _modelStatus.value = "Ready: ${model.name}"
            _isModelReady.value = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _isModelReady.value = false
            _modelStatus.value = "Model unavailable: ${error.message ?: "could not load model"}"
        }
    }

    fun send(input: String, task: AssistantTask? = null) {
        val text = input.trim()
        val activeEngine = engine
        if (text.isEmpty() || _isGenerating.value || !_isModelReady.value || activeEngine == null) return

        _isGenerating.value = true
        viewModelScope.launch {
            try {
                val userMessage = ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    role = "User",
                    content = text,
                    createdAt = System.currentTimeMillis()
                )
                repository.saveMessage(userMessage)

                var response = ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    role = "MITRA",
                    content = "",
                    createdAt = System.currentTimeMillis()
                )
                val history = repository.getRecentMessages().filter { it.id != userMessage.id }
                try {
                    LocalOrchestrator(activeEngine).respond(
                        text,
                        history,
                        task ?: LocalOrchestrator.classify(text)
                    )
                        .collect { chunk ->
                            response = response.copy(content = response.content + chunk)
                            repository.saveMessage(response)
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    response = response.copy(
                        content = "I couldn't run the local model: ${error.message ?: "unknown error"}"
                    )
                    repository.saveMessage(response)
                }
            } finally {
                _isGenerating.value = false
            }
        }

    }

    fun startVoiceCapture() {
        if (_isRecording.value || _isGenerating.value) return
        voiceCaptureJob?.cancel()
        voiceCaptureJob = viewModelScope.launch(Dispatchers.IO) {
            if (!pushToTalkRecorder.start()) {
                _isRecording.value = false
                _voiceStatus.value = "Microphone permission or audio device unavailable"
                return@launch
            }
            _isRecording.value = true
            _voiceStatus.value = "Listening..."
            while (pushToTalkRecorder.isRecording()) {
                pushToTalkRecorder.captureNextChunk()
            }
        }
    }

    fun stopVoiceCapture() {
        if (!_isRecording.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val audio = pushToTalkRecorder.stop()
            voiceCaptureJob?.cancel()
            voiceCaptureJob = null
            _isRecording.value = false
            _voiceStatus.value = if (audio.samples.isEmpty()) {
                "No speech captured"
            } else {
                "Captured ${audio.samples.size / (audio.sampleRate / 1000)} ms; offline STT adapter not installed"
            }
        }
    }

    override fun onCleared() {
        voiceCaptureJob?.cancel()
        pushToTalkRecorder.releaseNow()
        engine?.releaseNow()
        engine = null
        super.onCleared()
    }
}
