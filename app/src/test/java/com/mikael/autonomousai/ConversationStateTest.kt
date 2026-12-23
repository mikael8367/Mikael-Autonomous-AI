package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationStateTest {
    @Test
    fun recognizesEveryPersistedTransientAssistantStatus() {
        val statuses = listOf(
            "Pensando...",
            "Pensando com Qwen 3 0.6B...",
            "Carregando Qwen 3 0.6B da memória local...",
            "Baixando SmolLM2 360M Instruct • aprox. 271 MB...",
            "Pesquisando na Internet...",
            "Consultando o GitHub...",
            "Preparando ferramenta...",
            "Resultado da ferramenta recebido. Preparando a resposta..."
        )

        statuses.forEach { status ->
            val recovered = ConversationState.interruptedMessage(status)
            assertTrue("Status não reconhecido: $status", recovered?.contains("interrompida") == true)
        }
    }

    @Test
    fun doesNotRewriteNormalAssistantAnswers() {
        assertNull(ConversationState.interruptedMessage("Olá! Como posso ajudar?"))
        assertNull(ConversationState.interruptedMessage("Estou pesquisando na Internet para você."))
        assertNull(ConversationState.interruptedMessage("Baixando arquivos de exemplo é uma etapa do tutorial."))
    }

    @Test
    fun recoveryMessageIsStable() {
        val first = ConversationState.interruptedMessage("Pensando...")
        val second = ConversationState.interruptedMessage("Pensando com Qwen 3 0.6B...")
        assertEquals(first, second)
    }
}
