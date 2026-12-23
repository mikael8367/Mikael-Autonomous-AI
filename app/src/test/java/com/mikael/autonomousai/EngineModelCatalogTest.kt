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
    fun everyCatalogEntryHasAnExplicitConsistentDownloadContract() {
        val expected = mapOf(
            "smollm2-360m" to Triple(
                "unsloth/SmolLM2-360M-Instruct-GGUF",
                "SmolLM2-360M-Instruct-Q4_K_M.gguf",
                "HuggingFaceTB/SmolLM2-360M-Instruct"
            ),
            "qwen25-0.5b" to Triple(
                "mradermacher/Qwen2.5-0.5B-Instruct-GGUF",
                "Qwen2.5-0.5B-Instruct.Q4_K_M.gguf",
                "Qwen/Qwen2.5-0.5B-Instruct"
            ),
            "qwen25-coder-0.5b" to Triple(
                "bartowski/Qwen2.5-Coder-0.5B-Instruct-GGUF",
                "Qwen2.5-Coder-0.5B-Instruct-Q4_K_M.gguf",
                "Qwen/Qwen2.5-Coder-0.5B-Instruct"
            ),
            "qwen3-0.6b" to Triple(
                "bartowski/Qwen_Qwen3-0.6B-GGUF",
                "Qwen_Qwen3-0.6B-Q4_K_M.gguf",
                "Qwen/Qwen3-0.6B"
            ),
            "qwen3-1.7b" to Triple(
                "bartowski/Qwen_Qwen3-1.7B-GGUF",
                "Qwen_Qwen3-1.7B-Q4_K_M.gguf",
                "Qwen/Qwen3-1.7B"
            ),
            "qwen3-4b" to Triple(
                "bartowski/Qwen_Qwen3-4B-GGUF",
                "Qwen_Qwen3-4B-Q4_K_M.gguf",
                "Qwen/Qwen3-4B"
            ),
            "qwen3-8b" to Triple(
                "bartowski/Qwen_Qwen3-8B-GGUF",
                "Qwen_Qwen3-8B-Q4_K_M.gguf",
                "Qwen/Qwen3-8B"
            ),
            "qwen3-14b" to Triple(
                "bartowski/Qwen_Qwen3-14B-GGUF",
                "Qwen_Qwen3-14B-Q4_K_M.gguf",
                "Qwen/Qwen3-14B"
            ),
            "qwen3-32b" to Triple(
                "bartowski/Qwen_Qwen3-32B-GGUF",
                "Qwen_Qwen3-32B-Q4_K_M.gguf",
                "Qwen/Qwen3-32B"
            ),
            "qwen25-1.5b" to Triple(
                "bartowski/Qwen2.5-1.5B-Instruct-GGUF",
                "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
                "Qwen/Qwen2.5-1.5B-Instruct"
            ),
            "qwen25-3b" to Triple(
                "bartowski/Qwen2.5-3B-Instruct-GGUF",
                "Qwen2.5-3B-Instruct-Q4_K_M.gguf",
                "Qwen/Qwen2.5-3B-Instruct"
            )
        )

        assertEquals(expected.keys, EngineModelCatalog.models.map { it.id }.toSet())
        EngineModelCatalog.models.forEach { model ->
            val contract = expected.getValue(model.id)
            assertEquals("Repository mismatch for ${model.id}", contract.first, model.repositoryId)
            assertEquals("File mismatch for ${model.id}", contract.second, model.weightFileName)
            assertEquals("Tokenizer mismatch for ${model.id}", contract.third, model.tokenizerRepositoryId)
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
