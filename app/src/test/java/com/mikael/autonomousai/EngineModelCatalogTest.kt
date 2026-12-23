package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineModelCatalogTest {

    @Test
    fun catalogHasUniqueIdsAndValidDownloadMetadata() {
        val models = EngineModelCatalog.models

        assertEquals(11, models.size)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        models.forEach { model ->
            assertTrue(model.id.isNotBlank())
            assertTrue(model.name.isNotBlank())
            assertTrue(model.repositoryId.contains("/"))
            assertTrue(model.tokenizerRepositoryId.contains("/"))
            assertTrue(model.weightFileName.endsWith(".gguf"))
            assertTrue(model.downloadBytes > 0L)
            assertTrue(model.minimumFreeBytes >= model.downloadBytes)
            assertTrue(model.recommendedRamGb > 0)
        }
    }

    @Test
    fun lightweightDefaultIsRecommendedForGalaxyA12() {
        val model = EngineModelCatalog.defaultModel

        assertEquals("qwen3-0.6b", model.id)
        assertTrue(model.recommendedForGalaxyA12)
        assertEquals(3, model.recommendedRamGb)
    }

    @Test
    fun everyDownloadModelCanBeFoundById() {
        EngineModelCatalog.models.forEach { model ->
            assertNotNull(EngineModelCatalog.find(model.id))
        }
        assertFalse(EngineModelCatalog.find("not-a-real-model") != null)
    }

    @Test
    fun everyCatalogEntryMatchesTheActualOndeDownloadConfig() {
        EngineModelCatalog.models.forEach { model ->
            val config = model.config()
            assertEquals("Repository mismatch for ${model.id}", model.repositoryId, config.modelId)
            assertTrue("GGUF file mismatch for ${model.id}", model.weightFileName in config.files)
            assertEquals("Tokenizer mismatch for ${model.id}", model.tokenizerRepositoryId, config.tokModelId)
        }
    }

    @Test
    fun compactModelsUseTheExpectedGgufRepositoriesAndFiles() {
        val smol = EngineModelCatalog.find("smollm2-360m")!!
        assertEquals("unsloth/SmolLM2-360M-Instruct-GGUF", smol.config().modelId)
        assertEquals(listOf("SmolLM2-360M-Instruct-Q4_K_M.gguf"), smol.config().files)
        assertTrue(smol.recommendedForGalaxyA12)
        assertEquals(2, smol.recommendedRamGb)

        val qwen = EngineModelCatalog.find("qwen25-0.5b")!!
        assertEquals("mradermacher/Qwen2.5-0.5B-Instruct-GGUF", qwen.config().modelId)
        assertEquals("Qwen/Qwen2.5-0.5B-Instruct", qwen.config().tokModelId)

        val coder = EngineModelCatalog.find("qwen25-coder-0.5b")!!
        assertEquals("bartowski/Qwen2.5-Coder-0.5B-Instruct-GGUF", coder.config().modelId)
        assertEquals("Qwen/Qwen2.5-Coder-0.5B-Instruct", coder.config().tokModelId)
        assertTrue(coder.recommendedForGalaxyA12)
    }
}
