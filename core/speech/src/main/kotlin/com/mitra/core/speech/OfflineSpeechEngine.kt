package com.mitra.core.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class PcmAudio(
    val samples: ShortArray,
    val sampleRate: Int
)

interface OfflineSttEngine {
    suspend fun transcribe(audio: PcmAudio): String
}

interface OfflineTtsEngine {
    suspend fun synthesize(text: String): PcmAudio
}

class PushToTalkRecorder(private val context: Context) {
    private val mutex = Mutex()
    private val recording = AtomicBoolean(false)
    private var recorder: AudioRecord? = null
    private val captured = mutableListOf<Short>()

    suspend fun start(): Boolean = mutex.withLock {
        if (recording.get()) return@withLock true
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withLock false
        }

        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufferSize <= 0) return@withLock false

        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufferSize * 2
            )
        } catch (_: SecurityException) {
            return@withLock false
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            return@withLock false
        }

        captured.clear()
        recorder = audioRecord
        recording.set(true)
        try {
            audioRecord.startRecording()
        } catch (_: IllegalStateException) {
            recording.set(false)
            audioRecord.release()
            recorder = null
            return@withLock false
        }
        if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            recording.set(false)
            audioRecord.release()
            recorder = null
            return@withLock false
        }
        true
    }

    suspend fun captureNextChunk(chunkSize: Int = 1_024): Int = withContext(Dispatchers.IO) {
        val audioRecord = recorder ?: return@withContext 0
        if (!recording.get()) return@withContext 0
        val buffer = ShortArray(chunkSize)
        val count = audioRecord.read(buffer, 0, buffer.size)
        if (count <= 0) return@withContext 0
        synchronized(captured) {
            for (index in 0 until count) captured += buffer[index]
        }
        count
    }

    fun isRecording(): Boolean = recording.get()

    suspend fun stop(): PcmAudio = mutex.withLock {
        recording.set(false)
        val audioRecord = recorder
        recorder = null
        if (audioRecord != null) {
            try {
                audioRecord.stop()
            } finally {
                audioRecord.release()
            }
        }
        val samples = synchronized(captured) {
            captured.toShortArray()
        }
        PcmAudio(samples = samples, sampleRate = SAMPLE_RATE)
    }

    suspend fun close() = withContext(NonCancellable + Dispatchers.IO) {
        stop()
    }

    fun releaseNow() {
        recording.set(false)
        recorder?.let { audioRecord ->
            try {
                if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop()
                }
            } finally {
                audioRecord.release()
            }
        }
        recorder = null
    }

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
