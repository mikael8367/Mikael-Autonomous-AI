package com.mikael.autonomousai

import android.content.Context
import com.ondeinference.onde.OndeInference
import com.ondeinference.onde.OndeMessage
import com.ondeinference.onde.OndeModels
import com.ondeinference.onde.OndeSampling
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Adapter for Onde Inference. The SDK ships the native CPU runtime and
 * manages its own Hugging Face model cache in the app-private files directory.
 */
internal class OnDeviceInferenceEngine(context: Context) {
    private val engine = OndeInference(context.applicationContext)
    private val mutex = Mutex()

    @Volatile
    private var loaded = false

    @Volatile
    private var activeConversationId: String? = null

    fun isLoaded(): Boolean = loaded

    fun isModelCached(): Boolean {
        return try {
            val root = engine.modelCacheDir
            root.exists() && root.walkTopDown().any { file ->
                file.isFile &&
                    file.extension.equals("gguf", ignoreCase = true) &&
                    file.length() >= MIN_MODEL_CACHE_BYTES
            }
        } catch (_: Exception) {
            false
        }
    }

    fun modelCachePath(): String = engine.modelCacheDir.absolutePath

    suspend fun prepare(): Double = mutex.withLock {
        if (loaded) return@withLock 0.0
        val elapsed = engine.loadModel(
            config = OndeModels.qwen3_0_6b(),
            systemPrompt = SYSTEM_PROMPT,
            sampling = OndeSampling.mobile()
        )
        loaded = true
        activeConversationId = null
        elapsed
    }

    suspend fun chat(
        conversationId: String,
        prompt: String,
        previousMessages: List<Pair<String, String>> = emptyList()
    ): String = mutex.withLock {
        if (!loaded) {
            engine.loadModel(
                config = OndeModels.qwen3_0_6b(),
                systemPrompt = SYSTEM_PROMPT,
                sampling = OndeSampling.mobile()
            )
            loaded = true
        }

        if (activeConversationId != conversationId) {
            engine.clearHistory()
            previousMessages.forEach { (role, text) ->
                if (text.isNotBlank()) {
                    when (role) {
                        "user" -> engine.pushHistory(OndeMessage.user(text))
                        "assistant" -> engine.pushHistory(OndeMessage.assistant(text))
                    }
                }
            }
            activeConversationId = conversationId
        }

        engine.chat(prompt).text
    }

    suspend fun unload(): String? = mutex.withLock {
        if (!loaded) return@withLock null
        val result = engine.unload()
        loaded = false
        activeConversationId = null
        result
    }

    private companion object {
        const val MIN_MODEL_CACHE_BYTES = 350_000_000L
        const val SYSTEM_PROMPT =
            "Você é Mikael AI, um assistente útil e cuidadoso, com foco em programação Android, Kotlin, Java e desenvolvimento de software. Responda em português brasileiro, seja claro e não invente informações. Quando não souber, diga que não sabe."
    }
}

internal object LocalInferenceRuntime {
    @Volatile
    private var instance: OnDeviceInferenceEngine? = null

    fun get(context: Context): OnDeviceInferenceEngine {
        return instance ?: synchronized(this) {
            instance ?: OnDeviceInferenceEngine(context.applicationContext).also { instance = it }
        }
    }
}
