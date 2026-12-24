package com.mikael.autonomousai

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Allowlisted network tools for the local agent.
 * Secrets are read only by this class and are never placed in prompts or results.
 */
internal class AgentToolClient(
    private val githubTokenStore: GitHubTokenStore,
    private val exaApiKeyStore: ExaApiKeyStore
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }
    fun executeRead(call: AgentToolCall, approvedWebSearchQuery: String? = null): String = when (call.name) {
        "search_web" -> searchWeb(
            AgentToolProtocol.requireMatchingApprovedWebQuery(
                call.arguments.optString("query"), approvedWebSearchQuery
            )
        )
        "github_list_repositories" -> listRepositories()
        "github_count_repositories" -> countRepositories()
        "github_search_repositories" -> searchRepositories(required(call.arguments, "query"))
        "github_get_repository" -> getRepository(
            required(call.arguments, "owner"),
            required(call.arguments, "repo")
        )
        "github_list_branches" -> listBranches(
            required(call.arguments, "owner"),
            required(call.arguments, "repo")
        )
        "github_get_file" -> getFile(
            required(call.arguments, "owner"),
            required(call.arguments, "repo"),
            required(call.arguments, "path"),
            call.arguments.optString("branch").takeIf { it.isNotBlank() }
        )
        "github_list_files" -> listFiles(
            required(call.arguments, "owner"),
            required(call.arguments, "repo"),
            call.arguments.optString("path"),
            call.arguments.optString("branch").takeIf { it.isNotBlank() }
        )
        "github_search_code" -> searchCode(
            required(call.arguments, "owner"),
            required(call.arguments, "repo"),
            required(call.arguments, "query")
        )
        "github_list_issues" -> listIssues(
            required(call.arguments, "owner"),
            required(call.arguments, "repo")
        )
        "github_list_pull_requests" -> listPullRequests(
            required(call.arguments, "owner"),
            required(call.arguments, "repo")
        )
        "github_get_workflow_jobs" -> listWorkflowJobs(
            required(call.arguments, "owner"),
            required(call.arguments, "repo"),
            required(call.arguments, "run_id")
        )
        "github_get_workflow_runs" -> listWorkflowRuns(
            required(call.arguments, "owner"),
            required(call.arguments, "repo")
        )
        else -> throw IllegalArgumentException("Ferramenta de leitura não reconhecida: ${call.name}")
    }

    fun executeApprovedWrite(call: AgentToolCall): String = when (call.name) {
        "github_write_file" -> writeFile(call.arguments)
        "github_write_files" -> writeFiles(call.arguments)
        "github_create_issue" -> createIssue(call.arguments)
        "github_create_repository" -> createRepository(call.arguments)
        "github_create_branch" -> createBranch(call.arguments)
        "github_create_pull_request" -> createPullRequest(call.arguments)
        "github_merge_pull_request" -> mergePullRequest(call.arguments)
        "github_comment_issue" -> commentIssue(call.arguments)
        "github_dispatch_workflow" -> dispatchWorkflow(call.arguments)
        "github_rerun_workflow" -> rerunWorkflow(call.arguments)
        "github_cancel_workflow" -> cancelWorkflow(call.arguments)
        "github_delete_file" -> deleteFile(call.arguments)
        "github_delete_branch" -> deleteBranch(call.arguments)
        else -> throw IllegalArgumentException("Ação de escrita não reconhecida.")
    }

    fun writePreview(call: AgentToolCall): String {
        return when (call.name) {
            "search_web" -> AgentToolProtocol.webSearchApprovalText(call.arguments.optString("query"))
            "github_write_file" -> {
                val owner = required(call.arguments, "owner")
                val repo = required(call.arguments, "repo")
                val file = AgentToolProtocol.reviewFiles(call).single()
                val branch = call.arguments.optString("branch").trim().takeIf { it.isNotBlank() }
                    ?.let { AgentToolProtocol.normalizedBranchName(it) }
                    ?: "(branch padrão do repositório)"
                val message = AgentToolProtocol.normalizedCommitMessage(required(call.arguments, "message"))
                "Repositório: $owner/$repo\nArquivo: ${file.path}\nBranch: $branch\nCommit: $message\nConteúdo integral será exibido na tela de revisão."
            }
            "github_write_files" -> {
                val plan = AgentToolProtocol.prepareBatchReview(call)
                "Criar um commit com ${plan.files.size} arquivo(s) em ${plan.owner}/${plan.repo} na branch ${plan.branch}.\n" +
                    "Mensagem: ${plan.message}\nArquivos (conteúdo integral será revisado um por vez):\n" +
                    plan.files.joinToString("\n") { it.path }
            }
            "github_create_issue" -> AgentToolProtocol.issueApprovalText(call)
            "github_create_repository" -> "Criar repositório na conta conectada:\nNome: ${required(call.arguments, "name")}\nDescrição: ${call.arguments.optString("description")}\nPrivado: ${call.arguments.optBoolean("private", false)}"
            "github_create_branch" -> "Criar branch em ${required(call.arguments, "owner")}/${required(call.arguments, "repo")}:\nNome: ${required(call.arguments, "branch")}\nBase: ${required(call.arguments, "from_branch")}"
            "github_create_pull_request" -> AgentToolProtocol.pullRequestApprovalText(call)
            "github_merge_pull_request" -> "Mesclar PR #${required(call.arguments, "pull_number")} em ${required(call.arguments, "owner")}/${required(call.arguments, "repo")}. Método: ${call.arguments.optString("merge_method", "squash")}. Esta ação integra alterações à branch de destino."
            "github_comment_issue" -> AgentToolProtocol.commentApprovalText(call)
            "github_dispatch_workflow" -> "Disparar workflow ${required(call.arguments, "workflow_id")} em ${required(call.arguments, "owner")}/${required(call.arguments, "repo")} na branch ${required(call.arguments, "ref")}. Inputs: ${call.arguments.optJSONObject("inputs") ?: JSONObject()}"
            "github_rerun_workflow" -> "Reexecutar execução Actions #${required(call.arguments, "run_id")} em ${required(call.arguments, "owner")}/${required(call.arguments, "repo")}."
            "github_cancel_workflow" -> "Cancelar execução Actions #${required(call.arguments, "run_id")} em ${required(call.arguments, "owner")}/${required(call.arguments, "repo")}."
            "github_delete_file" -> "EXCLUIR arquivo ${required(call.arguments, "path")} de ${required(call.arguments, "owner")}/${required(call.arguments, "repo")} na branch ${required(call.arguments, "branch")}. Esta operação remove conteúdo do GitHub."
            "github_delete_branch" -> "EXCLUIR branch ${required(call.arguments, "branch")} de ${required(call.arguments, "owner")}/${required(call.arguments, "repo")}. Verifique se não contém trabalho não integrado."
            else -> "Ação não permitida."
        }
    }

    private fun searchWeb(query: String): String {
        val payload = AgentToolProtocol.webSearchPayload(query)
        val exactQuerySent = payload.getString("query")
        val key = exaApiKeyStore.read()?.takeIf { it.isNotBlank() }
            ?: return "Pesquisa web indisponível: salve uma chave da Exa em Configurações. A chave não é enviada ao modelo."
        val response = requestJson(
            url = "https://api.exa.ai/search",
            method = "POST",
            headers = mapOf("x-api-key" to key),
            body = payload
        )
        val results = response.optJSONArray("results") ?: JSONArray()
        if (results.length() == 0) return "A pesquisa não retornou resultados."
        return buildString {
            append("Resultados da pesquisa Exa para: ").append(exactQuerySent).append("\n")
            for (i in 0 until minOf(results.length(), 5)) {
                val item = results.optJSONObject(i) ?: continue
                append("\n[").append(i + 1).append("] ")
                    .append(item.optString("title", "Sem título")).append("\n")
                append("URL: ").append(item.optString("url")).append("\n")
                val highlights = item.optJSONArray("highlights")
                if (highlights != null) {
                    for (j in 0 until minOf(highlights.length(), 2)) {
                        append(highlights.optString(j).take(900)).append("\n")
                    }
                } else {
                    append(item.optString("text").take(900)).append("\n")
                }
                val published = item.optString("publishedDate")
                if (published.isNotBlank() && published != "null") append("Publicado: ").append(published).append("\n")
            }
            response.optJSONObject("costDollars")?.let {
                append("\nCusto reportado pela API: ").append(it.toString().take(200))
            }
        }.take(7000)
    }

    private fun countRepositories(): String {
        var page = 1
        var total = 0
        while (page <= 100) {
            val repos = githubRequest("/user/repos?per_page=100&page=$page&sort=updated") as? JSONArray
                ?: throw IllegalStateException("O GitHub retornou uma lista inválida de repositórios.")
            total += repos.length()
            if (repos.length() < 100) break
            page++
        }
        return "Sua conta conectada tem $total repositório(s) no GitHub."
    }

    private fun listRepositories(): String {
        val json = githubRequest("/user/repos?per_page=30&sort=updated")
        val array = json as? JSONArray ?: JSONArray()
        return buildString {
            append("Repositórios da conta conectada:\n")
            for (i in 0 until minOf(array.length(), 30)) {
                val repo = array.optJSONObject(i) ?: continue
                append("- ").append(repo.optString("full_name"))
                    .append(if (repo.optBoolean("private")) " (privado)" else " (público)")
                    .append(" | branch padrão: ").append(repo.optString("default_branch"))
                    .append(" | ").append(repo.optString("html_url")).append("\n")
            }
        }.take(6000)
    }

    private fun searchRepositories(query: String): String {
        val encoded = URLEncoder.encode(query.take(300), "UTF-8")
        val json = githubRequest("/search/repositories?q=$encoded&per_page=10") as JSONObject
        val items = json.optJSONArray("items") ?: JSONArray()
        return buildString {
            append("Repositórios encontrados:\n")
            for (i in 0 until minOf(items.length(), 10)) {
                val repo = items.optJSONObject(i) ?: continue
                append("- ").append(repo.optString("full_name"))
                    .append(" | ").append(repo.optString("description").take(180))
                    .append(" | ").append(repo.optString("html_url")).append("\n")
            }
        }.take(6000)
    }

    private fun getRepository(owner: String, repo: String): String {
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}") as JSONObject
        return JSONObject()
            .put("full_name", json.optString("full_name"))
            .put("description", json.optString("description"))
            .put("private", json.optBoolean("private"))
            .put("default_branch", json.optString("default_branch"))
            .put("html_url", json.optString("html_url"))
            .put("updated_at", json.optString("updated_at"))
            .toString()
    }

    private fun listBranches(owner: String, repo: String): String {
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/branches?per_page=50") as JSONArray
        return buildString {
            append("Branches de $owner/$repo:\n")
            for (i in 0 until minOf(json.length(), 50)) {
                val item = json.optJSONObject(i) ?: continue
                append("- ").append(item.optString("name"))
                    .append(" | ").append(item.optJSONObject("commit")?.optString("sha").orEmpty())
                    .append("\n")
            }
        }
    }

    private fun listFiles(owner: String, repo: String, path: String, branch: String?): String {
        val safePath = path.takeIf { it.isNotBlank() }?.let { validatePath(it) }
        val encodedPath = safePath?.split("/")?.joinToString("/") { segment(it) }.orEmpty()
        val suffix = branch?.let { "?ref=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        val pathPart = if (encodedPath.isBlank()) "" else "/$encodedPath"
        val result = githubRequest("/repos/${segment(owner)}/${segment(repo)}/contents$pathPart$suffix")
        val entries = when (result) {
            is JSONArray -> result
            is JSONObject -> JSONArray().put(result)
            else -> JSONArray()
        }
        return buildString {
            append("Arquivos em $owner/$repo/")
            if (safePath != null) append(safePath).append("/")
            append(" (").append(branch ?: "branch padrão").append("):").append("\n")
            for (i in 0 until minOf(entries.length(), 100)) {
                val item = entries.optJSONObject(i) ?: continue
                append("- ").append(item.optString("type"))
                    .append(" ").append(item.optString("path"))
                    .append(" | ").append(item.optString("html_url")).append("\n")
            }
        }.take(7000)
    }

    private fun listWorkflowRuns(owner: String, repo: String): String {
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/actions/runs?per_page=10") as JSONObject
        val runs = json.optJSONArray("workflow_runs") ?: JSONArray()
        return buildString {
            append("Últimas execuções do GitHub Actions em $owner/$repo:").append("\n")
            for (i in 0 until minOf(runs.length(), 10)) {
                val run = runs.optJSONObject(i) ?: continue
                append("- #").append(run.optInt("run_number"))
                    .append(" ").append(run.optString("name"))
                    .append(" | status: ").append(run.optString("status"))
                    .append(" | conclusão: ").append(run.optString("conclusion"))
                    .append(" | branch: ").append(run.optString("head_branch"))
                    .append(" | ").append(run.optString("html_url")).append("\n")
            }
        }
    }
    private fun searchCode(owner: String, repo: String, query: String): String {
        val q = URLEncoder.encode("$query repo:$owner/$repo", "UTF-8")
        val json = githubRequest("/search/code?q=$q&per_page=10") as JSONObject
        val items = json.optJSONArray("items") ?: JSONArray()
        return buildString {
            append("Resultados de código em $owner/$repo para '$query':\n")
            for (i in 0 until minOf(items.length(), 10)) {
                val item = items.optJSONObject(i) ?: continue
                append("- ").append(item.optString("path"))
                    .append(" | ").append(item.optString("html_url")).append("\n")
            }
            if (items.length() == 0) append("Nenhum arquivo correspondente encontrado.\n")
        }.take(6000)
    }

    private fun listIssues(owner: String, repo: String): String {
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/issues?state=open&per_page=20") as JSONArray
        return buildString {
            append("Issues abertas em $owner/$repo (pull requests excluídos):\n")
            var count = 0
            for (i in 0 until json.length()) {
                val item = json.optJSONObject(i) ?: continue
                if (item.has("pull_request")) continue
                count++
                append("- #").append(item.optInt("number")).append(" ")
                    .append(item.optString("title").take(180))
                    .append(" | ").append(item.optString("html_url")).append("\n")
            }
            if (count == 0) append("Nenhuma issue aberta.\n")
        }.take(6000)
    }

    private fun listPullRequests(owner: String, repo: String): String {
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/pulls?state=open&per_page=20") as JSONArray
        return buildString {
            append("Pull requests abertos em $owner/$repo:\n")
            for (i in 0 until minOf(json.length(), 20)) {
                val item = json.optJSONObject(i) ?: continue
                append("- #").append(item.optInt("number")).append(" ")
                    .append(item.optString("title").take(180))
                    .append(" | head: ").append(item.optJSONObject("head")?.optString("ref").orEmpty())
                    .append(" → base: ").append(item.optJSONObject("base")?.optString("ref").orEmpty())
                    .append(" | ").append(item.optString("html_url")).append("\n")
            }
        }.take(6000)
    }

    private fun listWorkflowJobs(owner: String, repo: String, runId: String): String {
        require(runId.matches(Regex("[0-9]{1,20}"))) { "ID de execução do Actions inválido." }
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/actions/runs/$runId/jobs?per_page=50") as JSONObject
        val jobs = json.optJSONArray("jobs") ?: JSONArray()
        return buildString {
            append("Jobs da execução $runId em $owner/$repo:\n")
            for (i in 0 until minOf(jobs.length(), 50)) {
                val item = jobs.optJSONObject(i) ?: continue
                append("- ").append(item.optString("name"))
                    .append(" | status: ").append(item.optString("status"))
                    .append(" | conclusão: ").append(item.optString("conclusion"))
                    .append(" | ").append(item.optString("html_url")).append("\n")
            }
        }.take(6000)
    }

    private fun getFile(owner: String, repo: String, path: String, branch: String?): String {
        val safePath = validatePath(path)
        val suffix = branch?.let { "?ref=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val json = githubRequest("/repos/${segment(owner)}/${segment(repo)}/contents/${safePath.split("/").joinToString("/") { segment(it) }}$suffix") as JSONObject
        if (json.optString("type") != "file") throw IllegalArgumentException("O caminho informado não é um arquivo comum.")
        if (json.optLong("size", 0L) > MAX_FILE_BYTES) {
            throw IllegalArgumentException("Arquivo maior que 800 KB. Use a tela do GitHub para consultar arquivos grandes.")
        }
        val encoded = json.optString("content").replace("\n", "").trim()
        if (encoded.isBlank()) throw IllegalStateException("GitHub não retornou o conteúdo do arquivo.")
        val decoded = Base64.decode(encoded, Base64.DEFAULT)
        return buildString {
            append("Arquivo: $owner/$repo/$safePath\n")
            append("Branch/ref: ").append(branch ?: "branch padrão").append("\n")
            append("SHA: ").append(json.optString("sha")).append("\n")
            append("Conteúdo:\n")
            append(String(decoded, Charsets.UTF_8))
        }.take(MAX_TOOL_OUTPUT_CHARS)
    }

    private data class ExistingGitTreeEntry(val mode: String, val type: String, val sha: String)

    /** Resolves existing file modes and rejects implicit directory/file replacement. */
    private fun resolveBatchFileModes(
        repoApiPath: String,
        rootTreeSha: String,
        files: List<AgentToolReviewFile>
    ): Map<String, String> {
        val childrenByTreeSha = mutableMapOf<String, Map<String, ExistingGitTreeEntry>>()

        fun children(treeSha: String): Map<String, ExistingGitTreeEntry> =
            childrenByTreeSha.getOrPut(treeSha) {
                val tree = githubRequest("$repoApiPath/git/trees/$treeSha") as JSONObject
                require(!tree.optBoolean("truncated", false)) {
                    "A árvore Git foi truncada; a gravação em lote foi bloqueada por segurança."
                }
                val entries = tree.optJSONArray("tree")
                    ?: throw IllegalStateException("GitHub não retornou os arquivos da árvore Git.")
                val byName = mutableMapOf<String, ExistingGitTreeEntry>()
                for (index in 0 until entries.length()) {
                    val item = entries.optJSONObject(index)
                        ?: throw IllegalStateException("Entrada inválida na árvore Git.")
                    val name = item.optString("path").takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("GitHub retornou um caminho vazio na árvore Git.")
                    val type = item.optString("type").takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("GitHub omitiu o tipo de uma entrada Git.")
                    val mode = item.optString("mode").takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("GitHub omitiu o modo de uma entrada Git.")
                    val sha = item.optString("sha").takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) }
                        ?: throw IllegalStateException("GitHub retornou SHA inválido na árvore Git.")
                    require(byName.put(name, ExistingGitTreeEntry(mode, type, sha)) == null) {
                        "GitHub retornou nomes duplicados na árvore Git."
                    }
                }
                byName
            }

        val result = mutableMapOf<String, String>()
        for (file in files) {
            var treeSha = rootTreeSha
            var mode: String? = null
            val segments = file.path.split("/")
            for (index in segments.indices) {
                val entry = children(treeSha)[segments[index]] ?: break
                if (index < segments.lastIndex) {
                    require(entry.type == "tree") {
                        "O caminho '${file.path}' atravessa um arquivo ou submódulo existente; nenhuma alteração foi enviada."
                    }
                    treeSha = entry.sha
                } else {
                    require(entry.type == "blob") {
                        "O caminho '${file.path}' já é um diretório ou submódulo; nada foi removido."
                    }
                    require(entry.mode == "100644" || entry.mode == "100755") {
                        "O modo especial do arquivo '${file.path}' não pode ser preservado com segurança."
                    }
                    mode = entry.mode
                }
            }
            result[file.path] = mode ?: "100644"
        }
        return result
    }

    private fun writeFiles(args: JSONObject): String {
        // Validate and normalize the entire approved payload before the first network call.
        val plan = AgentToolProtocol.prepareBatchReview(AgentToolCall("github_write_files", args))
        val owner = plan.owner
        val repo = plan.repo
        val branch = plan.branch
        val message = plan.message
        val files = plan.files
        val treeEntries = JSONArray()
        val api = "https://api.github.com/repos/" + segment(owner) + "/" + segment(repo)
        val branchPath = branch.split("/").joinToString("/") { segment(it) }
        val baseRef = githubRequest("/repos/" + segment(owner) + "/" + segment(repo) + "/git/ref/heads/" + branchPath) as JSONObject
        val baseSha = baseRef.optJSONObject("object")?.optString("sha").orEmpty()
        require(baseSha.matches(Regex("[0-9a-fA-F]{40}"))) { "SHA da branch inválido." }
        val baseCommit = githubRequest("/repos/" + segment(owner) + "/" + segment(repo) + "/git/commits/" + baseSha) as JSONObject
        val baseTree = baseCommit.optJSONObject("tree")?.optString("sha").orEmpty()
        require(baseTree.matches(Regex("[0-9a-fA-F]{40}"))) { "Árvore Git base inválida." }
        val fileModes = resolveBatchFileModes(
            "/repos/${segment(owner)}/${segment(repo)}", baseTree, files
        )

        for (file in files) {
            val path = file.path
            val content = file.content
            val blob = requestJson(
                api + "/git/blobs",
                "POST", token = githubToken(),
                body = JSONObject().put("content", content).put("encoding", "utf-8")
            )
            val blobSha = blob.optString("sha")
            require(blobSha.matches(Regex("[0-9a-fA-F]{40}"))) { "GitHub não retornou SHA válido para " + path + "." }
            treeEntries.put(AgentToolProtocol.gitTreeEntryPayload(path, fileModes[path], blobSha))
        }

        val tree = requestJson(
            api + "/git/trees",
            "POST", token = githubToken(),
            body = JSONObject().put("base_tree", baseTree).put("tree", treeEntries)
        )
        val treeSha = tree.optString("sha")
        require(treeSha.matches(Regex("[0-9a-fA-F]{40}"))) { "GitHub não retornou SHA válido para a árvore." }
        val commit = requestJson(
            api + "/git/commits",
            "POST", token = githubToken(),
            body = JSONObject().put("message", message).put("tree", treeSha).put("parents", JSONArray().put(baseSha))
        )
        val commitSha = commit.optString("sha")
        require(commitSha.matches(Regex("[0-9a-fA-F]{40}"))) { "GitHub não retornou SHA válido para o commit." }
        requestJson(
            api + "/git/refs/heads/" + branchPath,
            "PATCH", token = githubToken(),
            body = JSONObject().put("sha", commitSha).put("force", false)
        )
        return "Commit criado com " + files.size + " arquivo(s) em " + owner + "/" + repo +
            " na branch " + branch + ". SHA: " + commitSha + ". Atualização sem force push."
    }

    private fun writeFile(args: JSONObject): String {
        val owner = required(args, "owner")
        val repo = required(args, "repo")
        val reviewedFile = AgentToolProtocol.reviewFiles(AgentToolCall("github_write_file", args)).single()
        val path = reviewedFile.path
        val content = reviewedFile.content
        val message = AgentToolProtocol.normalizedCommitMessage(required(args, "message"))
        val branch = args.optString("branch").trim().takeIf { it.isNotBlank() }
            ?.let { AgentToolProtocol.normalizedBranchName(it) }
        val encodedPath = path.split("/").joinToString("/") { segment(it) }
        val basePath = "/repos/${segment(owner)}/${segment(repo)}/contents/$encodedPath"
        val query = branch?.let { "?ref=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()

        val existing = requestRaw("https://api.github.com$basePath$query", "GET", githubToken())
        val sha = when (existing.status) {
            200 -> JSONObject(existing.body).optString("sha").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("GitHub não informou SHA do arquivo existente.")
            404 -> null
            else -> throw githubError(existing.status, existing.body)
        }

        val body = JSONObject()
            .put("message", message)
            .put("content", java.util.Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8)))
        if (sha != null) body.put("sha", sha)
        if (branch != null) body.put("branch", branch)

        val result = requestJson(
            "https://api.github.com$basePath",
            "PUT",
            token = githubToken(),
            body = body
        )
        val commit = result.optJSONObject("commit")
        val htmlUrl = result.optJSONObject("content")?.optString("html_url")
        return "Arquivo gravado com sucesso após aprovação. Commit: ${commit?.optString("sha").orEmpty()} URL: ${htmlUrl.orEmpty()}"
    }

    private fun createIssue(args: JSONObject): String {
        val call = AgentToolCall("github_create_issue", args)
        val review = AgentToolProtocol.issueReview(call)
        val owner = review.owner
        val repo = review.repo
        val payload = AgentToolProtocol.issuePayload(call)
        val result = requestJson(
            "https://api.github.com/repos/${segment(owner)}/${segment(repo)}/issues",
            "POST",
            token = githubToken(),
            body = payload
        )
        return "Issue criada após aprovação: ${result.optString("html_url")}"
    }

    private fun createRepository(args: JSONObject): String {
        val name = required(args, "name")
        require(name.matches(Regex("[A-Za-z0-9._-]{1,100}"))) { "Nome de repositório inválido." }
        val body = JSONObject().put("name", name)
            .put("description", args.optString("description").take(350))
            .put("private", args.optBoolean("private", false))
            .put("auto_init", true)
        val result = requestJson("https://api.github.com/user/repos", "POST", token = githubToken(), body = body)
        return "Repositório criado: ${result.optString("full_name")} ${result.optString("html_url")}"
    }

    private fun createBranch(args: JSONObject): String {
        val owner = required(args, "owner"); val repo = required(args, "repo")
        val branch = validateBranchName(required(args, "branch")); val base = validateBranchName(required(args, "from_branch"))
        val basePath = base.split("/").joinToString("/") { segment(it) }
        val baseRef = githubRequest("/repos/${segment(owner)}/${segment(repo)}/git/ref/heads/" + basePath) as JSONObject
        val sha = baseRef.optJSONObject("object")?.optString("sha").orEmpty()
        require(sha.matches(Regex("[0-9a-fA-F]{40}"))) { "SHA da branch base inválido." }
        val payload = JSONObject().put("ref", "refs/heads/$branch").put("sha", sha)
        val result = requestJson("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/git/refs", "POST", token = githubToken(), body = payload)
        return "Branch criada: ${result.optString("ref")}"
    }

    private fun createPullRequest(args: JSONObject): String {
        val call = AgentToolCall("github_create_pull_request", args)
        val review = AgentToolProtocol.pullRequestReview(call)
        val owner = review.owner
        val repo = review.repo
        val payload = AgentToolProtocol.pullRequestPayload(call)
        val result=requestJson("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/pulls","POST",token=githubToken(),body=payload)
        return "Pull request criado: #${result.optInt("number")} ${result.optString("html_url")}"
    }

    private fun mergePullRequest(args: JSONObject): String {
        val owner=required(args,"owner"); val repo=required(args,"repo")
        val number=required(args,"pull_number"); require(number.matches(Regex("[0-9]{1,10}"))) { "Número de PR inválido." }
        val method=args.optString("merge_method","squash")
        require(method in setOf("merge","squash","rebase")) { "Método de merge inválido." }
        val payload=JSONObject().put("merge_method",method)
        val result=requestJson("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/pulls/$number/merge","PUT",token=githubToken(),body=payload)
        return "Resultado do merge do PR #$number: merged=${result.optBoolean("merged")} ${result.optString("message")}"
    }

    private fun commentIssue(args: JSONObject): String {
        val call = AgentToolCall("github_comment_issue", args)
        val review = AgentToolProtocol.commentReview(call)
        val owner = review.owner
        val repo = review.repo
        val number = review.issueNumber
        val payload = AgentToolProtocol.commentPayload(call)
        val result=requestJson("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/issues/$number/comments","POST",token=githubToken(),body=payload)
        return "Comentário publicado: ${result.optString("html_url")}"
    }

    private fun dispatchWorkflow(args: JSONObject): String {
        val owner=required(args,"owner"); val repo=required(args,"repo")
        val workflow=required(args,"workflow_id"); val ref=required(args,"ref")
        require(workflow.matches(Regex("[A-Za-z0-9._-]{1,120}"))) { "Identificador de workflow inválido." }
        val payload=JSONObject().put("ref",ref).put("inputs",args.optJSONObject("inputs") ?: JSONObject())
        requestRaw("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/actions/workflows/${segment(workflow)}/dispatches","POST",githubToken(),body=payload).also {
            if(it.status !in 200..299) throw githubError(it.status,it.body)
        }
        return "Workflow disparado em $ref. Consulte GitHub Actions para acompanhar."
    }

    private fun rerunWorkflow(args: JSONObject): String = workflowAction(args,"rerun")
    private fun cancelWorkflow(args: JSONObject): String = workflowAction(args,"cancel")
    private fun workflowAction(args: JSONObject, action: String): String {
        val owner=required(args,"owner"); val repo=required(args,"repo"); val run=required(args,"run_id")
        require(run.matches(Regex("[0-9]{1,20}"))) { "ID de execução inválido." }
        val response=requestRaw("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/actions/runs/$run/$action","POST",githubToken())
        if(response.status !in 200..299) throw githubError(response.status,response.body)
        return "Ação '$action' solicitada para a execução $run."
    }

    private fun deleteFile(args: JSONObject): String {
        val owner=required(args,"owner"); val repo=required(args,"repo")
        val path=validatePath(required(args,"path")); val branch=required(args,"branch")
        val url="https://api.github.com/repos/${segment(owner)}/${segment(repo)}/contents/${path.split("/").joinToString("/") { segment(it) }}"
        val current=githubRequest("/repos/${segment(owner)}/${segment(repo)}/contents/${path.split("/").joinToString("/") { segment(it) }}?ref=${URLEncoder.encode(branch,"UTF-8")}") as JSONObject
        val sha=current.optString("sha")
        require(sha.matches(Regex("[0-9a-fA-F]{40}"))) { "SHA do arquivo inválido." }
        val payload=JSONObject().put("message",required(args,"message").take(180)).put("sha",sha).put("branch",branch)
        val response=requestJson(url,"DELETE",token=githubToken(),body=payload)
        return "Arquivo removido após confirmação: ${response.optJSONObject("commit")?.optString("sha").orEmpty()}"
    }

    private fun deleteBranch(args: JSONObject): String {
        val owner=required(args,"owner"); val repo=required(args,"repo"); val branch=validateBranchName(required(args,"branch"))
        val repoInfo=githubRequest("/repos/${segment(owner)}/${segment(repo)}") as JSONObject
        val defaultBranch=repoInfo.optString("default_branch")
        require(branch != defaultBranch && branch != "main" && branch != "master") { "Exclusão da branch principal bloqueada por segurança." }
        val branchPath = branch.split("/").joinToString("/") { segment(it) }
        val response=requestRaw("https://api.github.com/repos/${segment(owner)}/${segment(repo)}/git/refs/heads/" + branchPath,"DELETE",githubToken())
        if(response.status !in 200..299) throw githubError(response.status,response.body)
        return "Branch $branch removida após confirmação."
    }

    private data class RawResponse(val status: Int, val body: String)

    private fun githubRequest(path: String): Any {
        val response = requestRaw("https://api.github.com$path", "GET", githubToken())
        if (response.status !in 200..299) throw githubError(response.status, response.body)
        return if (response.body.trimStart().startsWith("[")) JSONArray(response.body) else JSONObject(response.body)
    }

    private fun githubToken(): String =
        githubTokenStore.read()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("GitHub não conectado. Salve o PAT em Configurações.")

    private fun requestJson(
        url: String,
        method: String,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
        body: JSONObject? = null
    ): JSONObject {
        val response = requestRaw(url, method, token, headers, body)
        if (response.status !in 200..299) {
            if (url.contains("api.exa.ai")) {
                val message = when (response.status) {
                    400 -> "A Exa recusou os parâmetros da pesquisa. Verifique a consulta."
                    401, 403 -> "Chave da Exa inválida ou sem permissão."
                    402 -> "Crédito da pesquisa Exa esgotado. Confira o painel e os custos da Exa."
                    429 -> "Limite de pesquisa da Exa atingido."
                    else -> "A Exa respondeu HTTP ${response.status}."
                }
                throw IllegalStateException(message)
            }
            throw githubError(response.status, response.body)
        }
        return JSONObject(response.body)
    }

    private fun requestRaw(
        url: String,
        method: String,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
        body: JSONObject? = null
    ): RawResponse {
        val isGitHub = url.contains("api.github.com")
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", if (isGitHub) "application/vnd.github+json" else "application/json")
            .header("User-Agent", "Mikael-Autonomous-AI")
        if (isGitHub) {
            requestBuilder.header("X-GitHub-Api-Version", "2022-11-28")
            if (token != null) requestBuilder.header("Authorization", "Bearer $token")
        }
        headers.forEach { (name, value) -> requestBuilder.header(name, value) }

        val jsonBody = body?.toString()?.toRequestBody(JSON_MEDIA_TYPE)
        val request = when (method.uppercase()) {
            "GET" -> requestBuilder.get().build()
            "HEAD" -> requestBuilder.head().build()
            "POST" -> requestBuilder.post(jsonBody ?: ByteArray(0).toRequestBody(JSON_MEDIA_TYPE)).build()
            "PUT" -> requestBuilder.put(jsonBody ?: ByteArray(0).toRequestBody(JSON_MEDIA_TYPE)).build()
            "PATCH" -> requestBuilder.patch(jsonBody ?: ByteArray(0).toRequestBody(JSON_MEDIA_TYPE)).build()
            "DELETE" -> if (jsonBody != null) requestBuilder.delete(jsonBody).build() else requestBuilder.delete().build()
            else -> requestBuilder.method(method.uppercase(), jsonBody).build()
        }

        return httpClient.newCall(request).execute().use { response ->
            RawResponse(response.code, response.body?.string().orEmpty())
        }
    }

    private fun githubError(status: Int, body: String): IllegalStateException {
        val message = try { JSONObject(body).optString("message") } catch (_: Exception) { "" }
        val text = when (status) {
            401 -> "Token do GitHub inválido ou expirado."
            403 -> "GitHub negou a ação. Verifique permissões do token ou limite de API."
            404 -> "Repositório, branch ou arquivo não encontrado, ou sem acesso."
            409 -> "Conflito no GitHub; o arquivo ou branch pode ter mudado."
            422 -> "GitHub recusou a alteração. Verifique caminho, conteúdo e mensagem do commit."
            429 -> "Limite de requisições atingido."
            else -> "GitHub respondeu HTTP $status."
        }
        return IllegalStateException(if (message.isNotBlank()) "$text Detalhe: ${message.take(220)}" else text)
    }

    private fun required(args: JSONObject, key: String): String =
        args.optString(key).trim().takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalArgumentException("Campo obrigatório ausente: $key")

    private fun validateBranchName(branch: String): String =
        AgentToolProtocol.normalizedBranchName(branch)

    private fun validatePath(path: String): String = AgentToolProtocol.normalizedFilePath(path)

    private fun segment(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val MAX_FILE_BYTES = 800_000
        const val MAX_BATCH_BYTES = 1_500_000
        const val MAX_TOOL_OUTPUT_CHARS = 12_000
    }
}
