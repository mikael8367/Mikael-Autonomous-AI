package com.mikael.autonomousai

/**
 * Catálogo de modelos GGUF pequenos. Os arquivos são baixados somente após
 * confirmação explícita do usuário.
 */
internal data class LocalModel(
    val id: String,
    val name: String,
    val description: String,
    val fileName: String,
    val downloadUrl: String,
    val displaySize: String,
    val minimumBytes: Long,
    val recommendedFor: String
)

internal object LocalModelCatalog {
    val models = listOf(
        LocalModel(
            id = "smollm2-360m-instruct-q4km",
            name = "SmolLM2 360M Instruct",
            description = "Modelo compacto para tarefas simples. Tem foco maior em inglês.",
            fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
            displaySize = "aprox. 271 MB",
            minimumBytes = 240_000_000L,
            recommendedFor = "Menor espaço de armazenamento"
        ),
        LocalModel(
            id = "qwen25-05b-instruct-q4km",
            name = "Qwen2.5 0.5B Instruct",
            description = "Modelo pequeno com suporte multilíngue; opção inicial para português.",
            fileName = "Qwen2.5-0.5B-Instruct.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/mradermacher/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct.Q4_K_M.gguf",
            displaySize = "aprox. 398 MB",
            minimumBytes = 350_000_000L,
            recommendedFor = "Melhor opção inicial para português"
        )
    )

    fun find(id: String?): LocalModel? = models.firstOrNull { it.id == id }
}
