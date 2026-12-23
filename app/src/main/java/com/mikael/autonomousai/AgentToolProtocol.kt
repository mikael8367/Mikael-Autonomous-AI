package com.mikael.autonomousai

import org.json.JSONObject

internal data class AgentToolCall(
    val name: String,
    val arguments: JSONObject
)

internal object AgentToolProtocol {
    val systemInstructions = """
        Você é Mikael AI, um agente de programação Android e GitHub.
        Você pode chamar UMA ferramenta por vez. Para chamar, responda somente neste formato exato:
        <tool_call>{"tool":"NOME_DA_FERRAMENTA","arguments":{}}</tool_call>
        Não invente resultados. Aguarde o resultado da ferramenta antes de afirmar que uma ação aconteceu.
        Ferramentas disponíveis:
        - search_web: argumentos {"query":"pesquisa"}
        - github_list_repositories: argumentos {}
        - github_search_repositories: argumentos {"query":"texto"}
        - github_get_repository: argumentos {"owner":"conta","repo":"repositorio"}
        - github_list_branches: argumentos {"owner":"conta","repo":"repositorio"}
        - github_get_file: argumentos {"owner":"conta","repo":"repositorio","path":"caminho/arquivo","branch":"main"}\n        - github_list_files: argumentos {"owner":"conta","repo":"repositorio","path":"pasta","branch":"main"}\n        - github_get_workflow_runs: argumentos {"owner":"conta","repo":"repositorio"}
        - github_write_file: argumentos {"owner":"conta","repo":"repositorio","path":"caminho/arquivo","content":"arquivo completo","message":"mensagem do commit","branch":"main"}
        - github_create_issue: argumentos {"owner":"conta","repo":"repositorio","title":"título","body":"descrição"}
        A criação ou atualização de arquivo e a criação de issue SEMPRE exigem aprovação explícita do usuário no aplicativo.
        Nunca peça ao usuário para enviar tokens ou chaves na conversa. Nunca tente ler tokens, segredos ou variáveis privadas.
        Não existe ferramenta para apagar arquivos, apagar repositórios, apagar branches, fazer force push ou alterar permissões.
        Para programar: primeiro consulte os arquivos relevantes; só depois proponha alterações. Não invente o conteúdo atual de arquivos. Use a branch padrão do repositório (normalmente main) e nunca crie branches.
        Ao pesquisar, resuma os resultados e cite os URLs retornados pela ferramenta.
        Se uma ferramenta não estiver disponível, explique a limitação em vez de fingir que executou.
        """.trimIndent()

    fun parse(text: String): AgentToolCall? {
        val marker = Regex("<tool_call>\\s*", RegexOption.IGNORE_CASE).find(text) ?: return null
        val start = text.indexOf('{', marker.range.last + 1)
        if (start < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        var end = -1
        for (index in start until text.length) {
            val character = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    character == '\\\\' -> escaped = true
                    character == '"' -> inString = false
                }
                continue
            }
            when (character) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        end = index
                        break
                    }
                }
            }
        }
        if (end < start || depth != 0 || inString) return null

        return try {
            val json = JSONObject(text.substring(start, end + 1))
            val name = json.optString("tool").ifBlank { json.optString("name") }
            val arguments = json.optJSONObject("arguments")
                ?: json.optJSONObject("parameters")
                ?: JSONObject()
            if (name.isBlank()) null else AgentToolCall(name, arguments)
        } catch (_: Exception) {
            null
        }
    }

    fun requiresApproval(call: AgentToolCall): Boolean =
        call.name == "github_write_file" || call.name == "github_create_issue"
}
