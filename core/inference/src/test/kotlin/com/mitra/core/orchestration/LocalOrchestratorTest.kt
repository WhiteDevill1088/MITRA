package com.mitra.core.orchestration

import com.mitra.core.inference.InferenceRequest
import com.mitra.core.inference.LocalModelEngine
import com.mitra.core.vault.ChatMessageEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalOrchestratorTest {
    @Test
    fun promptStaysWithinBudgetAndKeepsAssistantSuffix() = runBlocking {
        val engine = CapturingEngine()
        val orchestrator = LocalOrchestrator(engine, maxContextTokens = 512, maxOutputTokens = 32)

        orchestrator.respond("long input ".repeat(1_000), emptyList()).toList()

        val prompt = requireNotNull(engine.request).prompt
        assertTrue(prompt.length <= 512 - 32)
        assertTrue(prompt.endsWith("\nAssistant:"))
    }

    @Test
    fun recentHistoryIsPreferredWithinBudget() = runBlocking {
        val engine = CapturingEngine()
        val orchestrator = LocalOrchestrator(engine, maxContextTokens = 512, maxOutputTokens = 32)
        val history = listOf(
            message("old", "old context ".repeat(1_000)),
            message("recent", "recent context")
        )

        orchestrator.respond("hello", history).toList()

        val prompt = requireNotNull(engine.request).prompt
        assertTrue(prompt.contains("recent context"))
        assertFalse(prompt.contains("old context"))
    }

    @Test
    fun classifiesSupportedTextTasks() {
        assertEquals(AssistantTask.SUMMARIZE, LocalOrchestrator.classify("Summarize this"))
        assertEquals(AssistantTask.PROOFREAD, LocalOrchestrator.classify("Proofread this"))
        assertEquals(AssistantTask.DRAFT_REPLY, LocalOrchestrator.classify("Draft a reply to this"))
        assertEquals(AssistantTask.SIMPLIFY, LocalOrchestrator.classify("Simplify this"))
        assertEquals(AssistantTask.GENERAL, LocalOrchestrator.classify("Hello"))
    }

    private fun message(role: String, content: String) = ChatMessageEntity(
        id = role,
        role = role,
        content = content,
        createdAt = 1L
    )

    private class CapturingEngine : LocalModelEngine {
        var request: InferenceRequest? = null

        override fun generate(request: InferenceRequest): Flow<String> {
            this.request = request
            return flowOf("ok")
        }
    }
}
