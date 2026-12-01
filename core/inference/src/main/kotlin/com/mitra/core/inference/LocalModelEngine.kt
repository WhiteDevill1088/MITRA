package com.mitra.core.inference

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class InferenceRequest(
    val prompt: String,
    val maxOutputTokens: Int
)

interface LocalModelEngine {
    fun generate(request: InferenceRequest): Flow<String>
}

class LlamaCppEngine private constructor(
    private val nativeBridge: NativeBridge,
    handle: Long
) : LocalModelEngine {
    private val handle = AtomicLong(handle)
    private val nativeLock = Any()

    override fun generate(request: InferenceRequest): Flow<String> = channelFlow {
        val error = withContext(Dispatchers.Default) {
            synchronized(nativeLock) {
                val activeHandle = handle.get()
                check(activeHandle != 0L) { "The local model is not loaded" }
                nativeBridge.generate(
                    activeHandle,
                    request.prompt,
                    request.maxOutputTokens,
                    object : NativeTokenCallback {
                        override fun onToken(text: String): Boolean = trySend(text).isSuccess
                    }
                )
            }
        }
        error?.let { throw IllegalStateException(it) }
    }.buffer(Channel.UNLIMITED)

    suspend fun close() {
        withContext(Dispatchers.IO) {
            synchronized(nativeLock) {
                val activeHandle = handle.getAndSet(0L)
                if (activeHandle != 0L) {
                    nativeBridge.destroy(activeHandle)
                }
            }
        }
    }

    fun releaseNow() {
        synchronized(nativeLock) {
            val activeHandle = handle.getAndSet(0L)
            if (activeHandle != 0L) {
                nativeBridge.destroy(activeHandle)
            }
        }
    }

    private interface NativeTokenCallback {
        fun onToken(text: String): Boolean
    }

    private class NativeBridge {
        external fun create(modelPath: String, contextTokens: Int, threads: Int): Long
        external fun generate(
            handle: Long,
            prompt: String,
            maxOutputTokens: Int,
            callback: NativeTokenCallback
        ): String?
        external fun destroy(handle: Long)

        companion object {
            init {
                System.loadLibrary("mitra_inference")
            }
        }
    }

    companion object {
        private const val CONTEXT_TOKENS = 2_048

        suspend fun load(modelPath: String): LlamaCppEngine {
            var loadedEngine: LlamaCppEngine? = null
            try {
                return withContext(Dispatchers.IO) {
                    val bridge = NativeBridge()
                    val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
                    val handle = bridge.create(modelPath, CONTEXT_TOKENS, threads)
                    check(handle != 0L) { "llama.cpp could not load the selected model" }
                    LlamaCppEngine(bridge, handle).also { loadedEngine = it }
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) {
                    loadedEngine?.releaseNow()
                }
                throw cancelled
            }
        }
    }
}
