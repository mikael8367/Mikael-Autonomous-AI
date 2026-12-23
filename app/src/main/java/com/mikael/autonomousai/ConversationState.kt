package com.mikael.autonomousai

/**
 * Recovery rules for transient assistant status messages persisted before an
 * asynchronous operation completes. If Android kills the process, these are
 * not final AI answers and must not remain as if the work succeeded.
 */
internal object ConversationState {
    private const val INTERRUPTED_MESSAGE =
        "A resposta foi interrompida porque o aplicativo foi fechado antes de terminar. Envie a mensagem novamente para continuar."

    fun interruptedMessage(text: String): String? {
        val status = text.trim()
        val wasTransient = status == "Pensando..." ||
            status.startsWith("Pensando com ") ||
            (status.startsWith("Carregando ") && status.contains(" da memória local")) ||
            (status.startsWith("Baixando ") && status.contains(" • ")) ||
            status == "Pesquisando na Internet..." ||
            status == "Consultando o GitHub..." ||
            status == "Preparando ferramenta..." ||
            status == "Resultado da ferramenta recebido. Preparando a resposta..."

        return if (wasTransient) INTERRUPTED_MESSAGE else null
    }
}
