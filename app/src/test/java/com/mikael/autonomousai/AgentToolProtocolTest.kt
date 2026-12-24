package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolProtocolTest {

    @Test
    fun simpleGreetingsStayInNormalConversationMode() {
        listOf("oi", "Oi!", "olá", "Bom dia", "boa tarde", "boa noite", "E aí?").forEach { greeting ->
            assertTrue("Greeting should be recognized: $greeting", AgentToolProtocol.isGreeting(greeting))
            assertEquals("Olá! Como posso ajudar?", AgentToolProtocol.greetingResponse(greeting))
            assertFalse("Greeting must not enable tools: $greeting", AgentToolProtocol.requiresTools(greeting))
        }
    }

    @Test
    fun ordinaryQuestionsDoNotReceiveToolSchemas() {
        val prompt = "Explique o que é Kotlin de forma simples."
        assertFalse(AgentToolProtocol.requiresTools(prompt))
        assertEquals(prompt, AgentToolProtocol.promptForModel(prompt))
    }

    @Test
    fun explicitGithubAndWebTasksReceiveOnDemandToolInstructions() {
        val githubPrompt = AgentToolProtocol.promptForModel("Analise o repositório mikael8367/Mikael-Autonomous-AI no GitHub.")
        assertTrue(githubPrompt.contains("<tool_call>"))
        assertTrue(githubPrompt.contains("github_get_repository"))

        val webPrompt = AgentToolProtocol.promptForModel("Pesquise na internet modelos GGUF leves.")
        assertTrue(webPrompt.contains("<tool_call>"))
        assertTrue(webPrompt.contains("search_web"))
        assertTrue(webPrompt.contains("Solicitação do usuário:\\nPesquise na internet modelos GGUF leves."))
    }

    @Test
    fun duplicateAdjacentParagraphsAreRemovedWithoutChangingUniqueText() {
        val input = "Primeiro parágrafo.\\n\\nPrimeiro parágrafo.\\n\\nSegundo parágrafo."
        assertEquals(
            "Primeiro parágrafo.\\n\\nSegundo parágrafo.",
            AgentToolProtocol.cleanAssistantResponse(input)
        )
    }

    @Test
    fun internalToolManualLeakIsDetected() {
        assertTrue(AgentToolProtocol.containsInternalToolLeak("Para ver as ferramentas, use github_list_files."))
        assertTrue(AgentToolProtocol.containsInternalToolLeak("<tool_call>{}"))
        assertFalse(AgentToolProtocol.containsInternalToolLeak("Olá! Como posso ajudar?"))
    }
    @Test
    fun parsesToolCallWithNestedJsonAndEscapedText() {
        val parsed = AgentToolProtocol.parse(
            """<tool_call>{"tool":"github_write_file","arguments":{"owner":"mikael8367","repo":"demo","path":"src/Main.kt","content":"val text = \"{hello}\"","message":"update"}}</tool_call>"""
        )

        assertNotNull(parsed)
        assertEquals("github_write_file", parsed?.name)
        assertEquals("src/Main.kt", parsed?.arguments?.getString("path"))
        assertTrue(parsed?.arguments?.getString("content")?.contains("{hello}") == true)
    }

    @Test
    fun acceptsParametersAlias() {
        val parsed = AgentToolProtocol.parse(
            """<tool_call>{"name":"search_web","parameters":{"query":"Kotlin Android"}}</tool_call>"""
        )

        assertNotNull(parsed)
        assertEquals("search_web", parsed?.name)
        assertEquals("Kotlin Android", parsed?.arguments?.getString("query"))
    }

    @Test
    fun malformedToolCallIsRejected() {
        assertNull(AgentToolProtocol.parse("""<tool_call>{"tool":"search_web","arguments":{"query":"x"}</tool_call>"""))
    }

    @Test
    fun webSearchRequiresPerCallApproval() {
        val search = AgentToolCall("search_web", org.json.JSONObject())
        val read = AgentToolCall("github_get_file", org.json.JSONObject())
        assertTrue(AgentToolProtocol.requiresApproval(search))
        assertFalse(AgentToolProtocol.requiresApproval(read))
    }

    @Test
    fun webApprovalShowsExactQueryAndRejectsOverLimit() {
        val rawQuery = "  consulta exata com espaços  "
        val canonical = "consulta exata com espaços"
        val preview = AgentToolProtocol.webSearchApprovalText(rawQuery)
        val payload = AgentToolProtocol.webSearchPayload(rawQuery)
        assertTrue(preview.contains("Consulta (${canonical.length}/1000 caracteres):\n$canonical"))
        assertTrue(preview.contains("no máximo 5 resultados"))
        assertTrue(preview.contains("${canonical.length}/1000"))
        assertEquals(canonical, AgentToolProtocol.normalizedWebSearchQuery(rawQuery))
        assertTrue(AgentToolProtocol.webSearchApprovalText("ok\u202Espoof").contains("⟦FORMAT/BIDI U+202E⟧"))
        assertEquals("ok\u202Espoof", AgentToolProtocol.webSearchPayload("ok\u202Espoof").getString("query"))
        assertEquals(canonical, payload.getString("query"))
        assertEquals(5, payload.getInt("numResults"))
        assertEquals(canonical, AgentToolProtocol.requireMatchingApprovedWebQuery(rawQuery, canonical))
        assertTrue(runCatching {
            AgentToolProtocol.requireMatchingApprovedWebQuery(rawQuery, null)
        }.isFailure)
        assertTrue(runCatching {
            AgentToolProtocol.requireMatchingApprovedWebQuery(rawQuery, "consulta diferente")
        }.isFailure)
        assertTrue(runCatching {
            AgentToolProtocol.webSearchApprovalText("x".repeat(1001))
        }.isFailure)
        assertTrue(runCatching { AgentToolProtocol.webSearchPayload("   ") }.isFailure)
    }

    private fun batchCall(files: org.json.JSONArray, message: String = "commit") = AgentToolCall(
        "github_write_files",
        org.json.JSONObject()
            .put("owner", "mikael8367")
            .put("repo", "demo")
            .put("branch", "main")
            .put("message", message)
            .put("files", files)
    )

    @Test
    fun batchReviewRetainsEveryFileContentInOriginalOrderIncludingWhitespace() {
        val whitespace = "  tabs\t and lines\n  "
        val input = org.json.JSONArray()
            .put(org.json.JSONObject().put("path", " one.txt ").put("content", whitespace))
            .put(org.json.JSONObject().put("path", "two.txt").put("content", "integral B\nsecond line"))
        val plan = AgentToolProtocol.prepareBatchReview(batchCall(input))
        assertEquals(2, plan.files.size)
        assertEquals("one.txt", plan.files[0].path) // Same trim normalization as the former required(path).
        assertEquals(whitespace, plan.files[0].content) // File bytes/text are not trimmed.
        assertEquals("two.txt", plan.files[1].path)
        assertEquals("integral B\nsecond line", plan.files[1].content)
    }

    @Test
    fun batchPreflightRejectsNormalizedDuplicatesBeforeAnyExecutionPlanExists() {
        val input = org.json.JSONArray()
            .put(org.json.JSONObject().put("path", "same.txt").put("content", "first"))
            .put(org.json.JSONObject().put("path", " same.txt ").put("content", "second"))
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(input)) }.isFailure)
    }

    @Test
    fun invalidLaterBatchFileFailsWholePreflight() {
        val input = org.json.JSONArray()
            .put(org.json.JSONObject().put("path", "valid.txt").put("content", "valid"))
            .put(org.json.JSONObject().put("path", "../invalid.txt").put("content", "bad"))
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(input)) }.isFailure)
    }

    @Test
    fun batchPreflightRejectsFileAndDirectoryPathConflicts() {
        val fileThenChild = org.json.JSONArray()
            .put(org.json.JSONObject().put("path", "assets").put("content", "file"))
            .put(org.json.JSONObject().put("path", "assets/logo.svg").put("content", "child"))
        val childThenFile = org.json.JSONArray()
            .put(org.json.JSONObject().put("path", "assets/logo.svg").put("content", "child"))
            .put(org.json.JSONObject().put("path", "assets").put("content", "file"))
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(fileThenChild)) }.isFailure)
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(childThenFile)) }.isFailure)
    }

    @Test
    fun filePathRejectsInvalidSegmentsAndNul() {
        listOf(".", "foo/./bar", "foo/", "a//b", "bad\u0000name").forEach { path ->
            assertTrue("Expected invalid path", runCatching {
                AgentToolProtocol.normalizedFilePath(path)
            }.isFailure)
        }
    }

    @Test
    fun branchNormalizationMatchesReviewAndRejectsInvalidGitRefs() {
        assertEquals("feature/cleanup", AgentToolProtocol.normalizedBranchName("  feature/cleanup  "))
        listOf("feature.", "feature/@{x", "bad branch", "a\\b", ".hidden", "@", "bad\u0000ref").forEach { branch ->
            assertTrue("Expected invalid branch: $branch", runCatching {
                AgentToolProtocol.normalizedBranchName(branch)
            }.isFailure)
        }
    }

    @Test
    fun commitMessageLimitRejectsInsteadOfTruncating() {
        val accepted = "m".repeat(AgentToolProtocol.MAX_COMMIT_MESSAGE_CHARS)
        assertEquals(accepted, AgentToolProtocol.normalizedCommitMessage("  $accepted  "))
        assertTrue(runCatching {
            AgentToolProtocol.normalizedCommitMessage("m".repeat(AgentToolProtocol.MAX_COMMIT_MESSAGE_CHARS + 1))
        }.isFailure)
        val files = org.json.JSONArray().put(org.json.JSONObject().put("path", "one.txt").put("content", "x"))
        assertEquals(accepted, AgentToolProtocol.prepareBatchReview(batchCall(files, " $accepted ")).message)
        assertTrue(runCatching {
            AgentToolProtocol.prepareBatchReview(batchCall(files, "m".repeat(181)))
        }.isFailure)
    }

    @Test
    fun batchPerFileReviewLimitIsExplicitAndTotalCountLimitRemains() {
        val maxFile = "x".repeat(AgentToolProtocol.MAX_REVIEW_FILE_BYTES.toInt())
        val acceptedFiles = org.json.JSONArray().put(
            org.json.JSONObject().put("path", "large.txt").put("content", maxFile)
        )
        assertEquals(maxFile, AgentToolProtocol.prepareBatchReview(batchCall(acceptedFiles)).files.single().content)
        val tooLarge = org.json.JSONArray().put(
            org.json.JSONObject().put("path", "large.txt").put("content", maxFile + "x")
        )
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(tooLarge)) }.isFailure)
        val tooMany = org.json.JSONArray()
        repeat(11) { tooMany.put(org.json.JSONObject().put("path", "$it.txt").put("content", "x")) }
        assertTrue(runCatching { AgentToolProtocol.prepareBatchReview(batchCall(tooMany)) }.isFailure)
    }

    @Test
    fun reviewSizeCalculationUsesUtf8BytesWithoutChangingTheContents() {
        assertEquals(2L, AgentToolProtocol.utf8LengthForReview("é"))
        assertEquals(4L, AgentToolProtocol.utf8LengthForReview("🚀"))
        assertEquals(7L, AgentToolProtocol.utf8LengthForReview("Aé🚀"))
    }

    @Test
    fun singleFileReviewPreservesWhitespaceAndUsesMobileSafeLimit() {
        val whitespace = " \t\n  "
        val call = AgentToolCall("github_write_file", org.json.JSONObject()
            .put("path", " a.txt ").put("content", whitespace))
        val file = AgentToolProtocol.reviewFiles(call).single()
        assertEquals("a.txt", file.path)
        assertEquals(whitespace, file.content)

        val max = "x".repeat(AgentToolProtocol.MAX_REVIEW_FILE_BYTES.toInt())
        val atLimit = AgentToolProtocol.reviewFiles(AgentToolCall("github_write_file", org.json.JSONObject()
            .put("path", "large.txt").put("content", max)))
        assertEquals(max, atLimit.single().content)
        assertTrue(runCatching {
            AgentToolProtocol.reviewFiles(AgentToolCall("github_write_file", org.json.JSONObject()
                .put("path", "large.txt").put("content", max + "x")))
        }.isFailure)
    }

    @Test
    fun invisibleAndControlCodePointsAreMarkedForReviewWithoutChangingRawContent() {
        val original = "start\u202Eevil\u202C zero\u200B tab\t end\n"
        val call = AgentToolCall("github_write_file", org.json.JSONObject()
            .put("path", "review.txt").put("content", original))
        val reviewedFile = AgentToolProtocol.reviewFiles(call).single()
        val visible = AgentToolProtocol.renderReviewText(reviewedFile.content)
        assertTrue(visible.contains("⟦FORMAT/BIDI U+202E⟧"))
        assertTrue(visible.contains("⟦FORMAT/BIDI U+202C⟧"))
        assertTrue(visible.contains("⟦FORMAT/BIDI U+200B⟧"))
        assertTrue(visible.contains("⟦CONTROL U+0009⟧"))
        assertTrue(AgentToolProtocol.renderReviewText("a\u00A0b").contains("⟦WHITESPACE U+00A0⟧"))
        assertTrue(AgentToolProtocol.renderReviewText(String(charArrayOf('\uD800'))).contains("⟦SURROGATE U+D800⟧"))
        assertTrue(visible.endsWith(" end\n"))
        assertEquals("  normal whitespace\n", AgentToolProtocol.renderReviewText("  normal whitespace\n"))
        assertEquals(original, reviewedFile.content) // Rendering remains display-only; the submitted content is unchanged.
    }

    @Test
    fun issuePullRequestAndCommentPreviewsShowWholePayloadExactly() {
        val issueBody = "issue " + "x".repeat(1400) + "\nlast line\u202E"
        val issue = AgentToolCall("github_create_issue", org.json.JSONObject()
            .put("owner", "mikael8367").put("repo", "demo").put("title", "  full issue  ").put("body", issueBody))
        assertTrue(AgentToolProtocol.issueApprovalText(issue).contains(AgentToolProtocol.renderReviewText(issueBody)))
        assertEquals("full issue", AgentToolProtocol.issuePayload(issue).getString("title"))
        assertEquals(issueBody, AgentToolProtocol.issuePayload(issue).getString("body"))

        val prBody = "description\n" + "y".repeat(1800)
        val pr = AgentToolCall("github_create_pull_request", org.json.JSONObject()
            .put("owner", "mikael8367").put("repo", "demo").put("title", "PR")
            .put("head", "feature").put("base", "main").put("body", prBody).put("draft", true))
        assertTrue(AgentToolProtocol.pullRequestApprovalText(pr).contains(AgentToolProtocol.renderReviewText(prBody)))
        val prPayload = AgentToolProtocol.pullRequestPayload(pr)
        assertEquals(prBody, prPayload.getString("body"))
        assertEquals("feature", prPayload.getString("head"))
        assertEquals("main", prPayload.getString("base"))
        assertTrue(prPayload.getBoolean("draft"))

        val commentBody = "comment " + "z".repeat(2200)
        val comment = AgentToolCall("github_comment_issue", org.json.JSONObject()
            .put("owner", "mikael8367").put("repo", "demo").put("issue_number", "17").put("body", commentBody))
        assertTrue(AgentToolProtocol.commentApprovalText(comment).contains(AgentToolProtocol.renderReviewText(commentBody)))
        assertEquals(commentBody, AgentToolProtocol.commentPayload(comment).getString("body"))
    }

    @Test
    fun mutationReviewLimitsRejectRatherThanSilentlyTruncate() {
        val tooLongBody = "x".repeat(AgentToolProtocol.MAX_MUTATION_BODY_CHARS + 1)
        val issue = AgentToolCall("github_create_issue", org.json.JSONObject()
            .put("owner", "o").put("repo", "r").put("title", "t").put("body", tooLongBody))
        assertTrue(runCatching { AgentToolProtocol.issueApprovalText(issue) }.isFailure)
        val comment = AgentToolCall("github_comment_issue", org.json.JSONObject()
            .put("owner", "o").put("repo", "r").put("issue_number", "1").put("body", tooLongBody))
        assertTrue(runCatching { AgentToolProtocol.commentPayload(comment) }.isFailure)
    }

    @Test
    fun gitTreeEntryRetainsExecutableModeAndDefaultsNewFilesToRegular() {
        val sha = "a".repeat(40)
        val executable = AgentToolProtocol.gitTreeEntryPayload("script.sh", "100755", sha)
        assertEquals("100755", executable.getString("mode"))
        assertEquals("script.sh", executable.getString("path"))
        assertEquals("100644", AgentToolProtocol.gitTreeEntryPayload("new.txt", null, sha).getString("mode"))
        assertTrue(runCatching { AgentToolProtocol.gitTreeEntryPayload("bad", "040000", sha) }.isFailure)
    }

    @Test
    fun onlyGitHubWritesRequireApproval() {
        val write = AgentToolCall("github_write_file", org.json.JSONObject())
        val issue = AgentToolCall("github_create_issue", org.json.JSONObject())
        val read = AgentToolCall("github_get_file", org.json.JSONObject())
        val merge = AgentToolCall("github_merge_pull_request", org.json.JSONObject())
        val delete = AgentToolCall("github_delete_branch", org.json.JSONObject())
        val dispatch = AgentToolCall("github_dispatch_workflow", org.json.JSONObject())
        val createRepo = AgentToolCall("github_create_repository", org.json.JSONObject())
        val batchWrite = AgentToolCall("github_write_files", org.json.JSONObject())
        val createBranch = AgentToolCall("github_create_branch", org.json.JSONObject())
        val createPr = AgentToolCall("github_create_pull_request", org.json.JSONObject())
        val comment = AgentToolCall("github_comment_issue", org.json.JSONObject())
        val rerun = AgentToolCall("github_rerun_workflow", org.json.JSONObject())
        val cancel = AgentToolCall("github_cancel_workflow", org.json.JSONObject())
        val deleteFile = AgentToolCall("github_delete_file", org.json.JSONObject())

        assertTrue(AgentToolProtocol.requiresApproval(write))
        assertTrue(AgentToolProtocol.requiresApproval(issue))
        assertTrue(AgentToolProtocol.requiresApproval(merge))
        assertTrue(AgentToolProtocol.requiresApproval(delete))
        assertTrue(AgentToolProtocol.requiresApproval(dispatch))
        assertTrue(AgentToolProtocol.requiresApproval(createRepo))
        assertTrue(AgentToolProtocol.requiresApproval(batchWrite))
        assertTrue(AgentToolProtocol.requiresApproval(createBranch))
        assertTrue(AgentToolProtocol.requiresApproval(createPr))
        assertTrue(AgentToolProtocol.requiresApproval(comment))
        assertTrue(AgentToolProtocol.requiresApproval(rerun))
        assertTrue(AgentToolProtocol.requiresApproval(cancel))
        assertTrue(AgentToolProtocol.requiresApproval(deleteFile))
        assertEquals(false, AgentToolProtocol.requiresApproval(read))
    }
}
