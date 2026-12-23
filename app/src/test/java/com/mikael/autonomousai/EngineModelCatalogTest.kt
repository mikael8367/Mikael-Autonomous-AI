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

        assertEquals(8, models.size)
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
}
