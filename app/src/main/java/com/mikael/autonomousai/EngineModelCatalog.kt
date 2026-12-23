package com.mikael.autonomousai

import com.ondeinference.onde.GgufModelConfig
import com.ondeinference.onde.OndeModels

/**
 * Models available through Onde Inference. The three compact GGUF entries use
 * the SDK's generic model config; the remaining entries use its verified
 * built-in presets. Sizes and RAM guidance are estimates, not guarantees.
 */
internal data class EngineModel(
    val id: String,
    val name: String,
    val description: String,
    val repositoryId: String,
    val tokenizerRepositoryId: String,
    val weightFileName: String,
    val downloadBytes: Long,
    val displaySize: String,
    val recommendedRamGb: Int,
    val minimumFreeBytes: Long,
    val deviceNote: String,
    val recommendedForGalaxyA12: Boolean = false
) {
    fun config(): GgufModelConfig = when (id) {
        "smollm2-360m" -> customConfig()
        "qwen25-0.5b" -> customConfig()
        "qwen25-coder-0.5b" -> customConfig()
        "qwen3-0.6b" -> OndeModels.qwen3_0_6b()
        "qwen3-1.7b" -> OndeModels.qwen3_1_7b()
        "qwen3-4b" -> OndeModels.qwen3_4b()
        "qwen3-8b" -> OndeModels.qwen3_8b()
        "qwen3-14b" -> OndeModels.qwen3_14b()
        "qwen3-32b" -> OndeModels.qwen3_32b()
        "qwen25-1.5b" -> OndeModels.qwen25_1_5b()
        "qwen25-3b" -> OndeModels.qwen25_3b()
        else -> throw IllegalArgumentException("Modelo não suportado: $id")
    }

    private fun customConfig() = GgufModelConfig(
        modelId = repositoryId,
        files = listOf(weightFileName),
        tokModelId = tokenizerRepositoryId,
        displayName = name,
        approxMemory = displaySize,
        chatTemplate = null
    )
}

internal object EngineModelCatalog {
    val models = listOf(
        EngineModel(
            id = "smollm2-360m",
            name = "SmolLM2 360M Instruct",
            description = "Modelo ultraleve para conversas curtas, resumos e tarefas simples. Tem foco maior em inglês.",
            repositoryId = "unsloth/SmolLM2-360M-Instruct-GGUF",
            tokenizerRepositoryId = "HuggingFaceTB/SmolLM2-360M-Instruct",
            weightFileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
            downloadBytes = 271_000_000L,
            displaySize = "aprox. 271 MB",
            recommendedRamGb = 2,
            minimumFreeBytes = 500_000_000L,
            deviceNote = "O menor modelo do catálogo; respostas e português podem ser mais limitados.",
            recommendedForGalaxyA12 = true
        ),
        EngineModel(
            id = "qwen25-0.5b",
            name = "Qwen2.5 0.5B Instruct",
            description = "Modelo pequeno e multilíngue, indicado para conversas simples em português.",
            repositoryId = "mradermacher/Qwen2.5-0.5B-Instruct-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen2.5-0.5B-Instruct",
            weightFileName = "Qwen2.5-0.5B-Instruct.Q4_K_M.gguf",
            downloadBytes = 398_000_000L,
            displaySize = "aprox. 398 MB",
            recommendedRamGb = 3,
            minimumFreeBytes = 650_000_000L,
            deviceNote = "Boa opção compacta para português; capacidade limitada em tarefas complexas.",
            recommendedForGalaxyA12 = true
        ),
        EngineModel(
            id = "qwen25-coder-0.5b",
            name = "Qwen2.5-Coder 0.5B Instruct",
            description = "Modelo compacto especializado em programação, explicação e geração de código curto.",
            repositoryId = "bartowski/Qwen2.5-Coder-0.5B-Instruct-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen2.5-Coder-0.5B-Instruct",
            weightFileName = "Qwen2.5-Coder-0.5B-Instruct-Q4_K_M.gguf",
            downloadBytes = 398_000_000L,
            displaySize = "aprox. 398 MB",
            recommendedRamGb = 3,
            minimumFreeBytes = 650_000_000L,
            deviceNote = "Opção leve para código; não é tão capaz quanto modelos maiores e ferramentas não são garantidas.",
            recommendedForGalaxyA12 = true
        ),
        EngineModel(
            id = "qwen3-0.6b",
            name = "Qwen 3 0.6B",
            description = "Modelo compacto para conversas e tarefas leves.",
            repositoryId = "bartowski/Qwen_Qwen3-0.6B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-0.6B",
            weightFileName = "Qwen_Qwen3-0.6B-Q4_K_M.gguf",
            downloadBytes = 500_000_000L,
            displaySize = "aprox. 0,5 GB",
            recommendedRamGb = 3,
            minimumFreeBytes = 850_000_000L,
            deviceNote = "Mais indicado para celulares com pouca RAM.",
            recommendedForGalaxyA12 = true
        ),
        EngineModel(
            id = "qwen3-1.7b",
            name = "Qwen 3 1.7B",
            description = "Modelo maior, com mais capacidade para instruções e ferramentas.",
            repositoryId = "bartowski/Qwen_Qwen3-1.7B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-1.7B",
            weightFileName = "Qwen_Qwen3-1.7B-Q4_K_M.gguf",
            downloadBytes = 1_300_000_000L,
            displaySize = "aprox. 1,3 GB",
            recommendedRamGb = 6,
            minimumFreeBytes = 1_600_000_000L,
            deviceNote = "Pode ficar lento ou falhar em aparelhos com 4 GB."
        ),
        EngineModel(
            id = "qwen25-1.5b",
            name = "Qwen 2.5 1.5B Instruct",
            description = "Modelo geral compacto, com foco em instruções.",
            repositoryId = "bartowski/Qwen2.5-1.5B-Instruct-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen2.5-1.5B-Instruct",
            weightFileName = "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            downloadBytes = 941_000_000L,
            displaySize = "aprox. 941 MB",
            recommendedRamGb = 6,
            minimumFreeBytes = 1_200_000_000L,
            deviceNote = "Uso de RAM acima dos modelos 0.5B e 0.6B."
        ),
        EngineModel(
            id = "qwen25-3b",
            name = "Qwen 2.5 3B Instruct",
            description = "Modelo geral de maior porte; exige mais memória.",
            repositoryId = "bartowski/Qwen2.5-3B-Instruct-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen2.5-3B-Instruct",
            weightFileName = "Qwen2.5-3B-Instruct-Q4_K_M.gguf",
            downloadBytes = 1_930_000_000L,
            displaySize = "aprox. 1,93 GB",
            recommendedRamGb = 8,
            minimumFreeBytes = 2_300_000_000L,
            deviceNote = "Não recomendado para Galaxy A12."
        ),
        EngineModel(
            id = "qwen3-4b",
            name = "Qwen 3 4B",
            description = "Modelo avançado, com suporte a chamadas de ferramentas no motor.",
            repositoryId = "bartowski/Qwen_Qwen3-4B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-4B",
            weightFileName = "Qwen_Qwen3-4B-Q4_K_M.gguf",
            downloadBytes = 2_700_000_000L,
            displaySize = "aprox. 2,7 GB",
            recommendedRamGb = 10,
            minimumFreeBytes = 3_200_000_000L,
            deviceNote = "Para celulares e tablets com muita RAM."
        ),
        EngineModel(
            id = "qwen3-8b",
            name = "Qwen 3 8B",
            description = "Modelo grande para dispositivos de alto desempenho.",
            repositoryId = "bartowski/Qwen_Qwen3-8B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-8B",
            weightFileName = "Qwen_Qwen3-8B-Q4_K_M.gguf",
            downloadBytes = 5_000_000_000L,
            displaySize = "aprox. 5 GB",
            recommendedRamGb = 16,
            minimumFreeBytes = 5_800_000_000L,
            deviceNote = "Não indicado para celulares com 4 GB de RAM."
        ),
        EngineModel(
            id = "qwen3-14b",
            name = "Qwen 3 14B",
            description = "Modelo muito grande; voltado a equipamentos com bastante memória.",
            repositoryId = "bartowski/Qwen_Qwen3-14B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-14B",
            weightFileName = "Qwen_Qwen3-14B-Q4_K_M.gguf",
            downloadBytes = 8_400_000_000L,
            displaySize = "aprox. 8,4 GB",
            recommendedRamGb = 24,
            minimumFreeBytes = 9_500_000_000L,
            deviceNote = "Não recomendado para smartphone."
        ),
        EngineModel(
            id = "qwen3-32b",
            name = "Qwen 3 32B",
            description = "Modelo muito grande para estações de trabalho.",
            repositoryId = "bartowski/Qwen_Qwen3-32B-GGUF",
            tokenizerRepositoryId = "Qwen/Qwen3-32B",
            weightFileName = "Qwen_Qwen3-32B-Q4_K_M.gguf",
            downloadBytes = 19_800_000_000L,
            displaySize = "aprox. 19,8 GB",
            recommendedRamGb = 32,
            minimumFreeBytes = 21_500_000_000L,
            deviceNote = "Não baixe em smartphone; exige equipamento de alto porte."
        )
    )

    val defaultModel: EngineModel
        get() = models.first { it.id == "qwen3-0.6b" }

    fun find(id: String?): EngineModel? = models.firstOrNull { it.id == id }
}
