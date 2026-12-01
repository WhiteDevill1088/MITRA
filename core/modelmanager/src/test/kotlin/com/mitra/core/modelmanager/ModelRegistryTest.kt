package com.mitra.core.modelmanager

import org.junit.Assert.assertThrows
import org.junit.Test

class ModelRegistryTest {
    @Test
    fun acceptsHttpsModelWithSha256AndBoundedSize() {
        ModelRegistry.validate(
            DownloadableModel(
                id = "test-model",
                displayName = "Test model",
                tier = ModelTier.ENTRY,
                downloadUrl = "https://models.example.org/test.gguf",
                sha256 = "a".repeat(64),
                expectedSizeBytes = 1_024
            )
        )
    }

    @Test
    fun rejectsNonHttpsAndMalformedChecksum() {
        val model = DownloadableModel(
            id = "test-model",
            displayName = "Test model",
            tier = ModelTier.ENTRY,
            downloadUrl = "http://models.example.org/test.gguf",
            sha256 = "invalid",
            expectedSizeBytes = 1_024
        )

        assertThrows(IllegalArgumentException::class.java) {
            ModelRegistry.validate(model)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ModelRegistry.validate(model.copy(
                downloadUrl = "https://models.example.org/test.gguf",
                sha256 = "invalid"
            ))
        }
    }
}
