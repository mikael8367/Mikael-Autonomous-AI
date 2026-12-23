package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelCatalogTest {
    @Test
    fun modelIdsAreUnique() {
        assertEquals(LocalModelCatalog.models.size, LocalModelCatalog.models.map { it.id }.toSet().size)
    }

    @Test
    fun everyModelHasSecureDownloadAndGgufFile() {
        LocalModelCatalog.models.forEach { model ->
            assertTrue(model.downloadUrl.startsWith("https://"))
            assertTrue(model.fileName.endsWith(".gguf", ignoreCase = true))
            assertTrue(model.minimumBytes > 0L)
        }
    }

    @Test
    fun qwenPortugueseRecommendationExists() {
        assertNotNull(LocalModelCatalog.find("qwen25-05b-instruct-q4km"))
    }
}
