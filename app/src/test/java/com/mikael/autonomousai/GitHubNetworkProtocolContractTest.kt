package com.mikael.autonomousai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline contract tests for the GitHub/network tool envelope.
 * These deliberately avoid invoking either HTTP client: their production URLs are fixed
 * to public services, so exercising transport here would violate the no-external-network rule.
 */
class GitHubNetworkProtocolContractTest {
    @Test
    fun parserReadsOneCompleteCallWithBracesAndEscapedTextInsideStringValues() {
        val text = """
            Antes da chamada.
            <TOOL_CALL>
            {"tool":"github_write_file","arguments":{"path":"src/{nested}/A.kt","content":"linha 1\n} {","metadata":{"safe":true}}}
            </tool_call>
            texto após a chamada
        """.trimIndent()

        val call = AgentToolProtocol.parse(text)

        assertEquals("github_write_file", call?.name)
        assertEquals("src/{nested}/A.kt", call?.arguments?.getString("path"))
        assertEquals("linha 1\n} {", call?.arguments?.getString("content"))
        assertTrue(call?.arguments?.getJSONObject("metadata")?.getBoolean("safe") == true)
    }

    @Test
    fun malformedAndNamelessEnvelopesFailClosed() {
        assertNull(AgentToolProtocol.parse("<tool_call>{\"tool\":\"github_get_file\""))
        assertNull(AgentToolProtocol.parse("<tool_call>{\"arguments\":{\"path\":\"README.md\"}}</tool_call>"))
        assertNull(AgentToolProtocol.parse("plain response without a tool envelope"))
    }

    @Test
    fun everyDocumentedGitHubMutationRequiresApproval() {
        val mutations = setOf(
            "github_write_file", "github_write_files", "github_create_issue",
            "github_create_repository", "github_create_branch", "github_create_pull_request",
            "github_merge_pull_request", "github_comment_issue", "github_dispatch_workflow",
            "github_rerun_workflow", "github_cancel_workflow", "github_delete_file",
            "github_delete_branch"
        )

        mutations.forEach { name ->
            assertTrue("$name must require explicit approval", AgentToolProtocol.requiresApproval(call(name)))
        }
    }

    @Test
    fun searchWebRequiresApprovalBeforeNetworkUse() {
        assertTrue(
            "search_web must require explicit approval before using the network",
            AgentToolProtocol.requiresApproval(call("search_web"))
        )
    }

    @Test
    fun readsAndUnknownActionsDoNotBecomeApprovedWrites() {
        val reads = setOf(
            "github_list_repositories", "github_search_repositories",
            "github_get_repository", "github_list_branches", "github_get_file",
            "github_list_files", "github_search_code", "github_list_issues",
            "github_list_pull_requests", "github_get_workflow_jobs", "github_get_workflow_runs"
        )

        reads.forEach { name ->
            assertFalse("$name is a read-only operation", AgentToolProtocol.requiresApproval(call(name)))
        }
        assertFalse(AgentToolProtocol.requiresApproval(call("github_delete_repository")))
    }

    @Test
    fun documentedToolInventoryHasNoDuplicateNames() {
        val toolPrompt = AgentToolProtocol.promptForModel("Abra o GitHub e consulte meu repositório")
        val documented = Regex("[a-z]+_[a-z_]+(?=\\()")
            .findAll(toolPrompt.substringAfter("Ferramentas de leitura:"))
            .map { it.value }
            .toList()

        assertTrue("protocol should document GitHub tools", documented.contains("github_get_file"))
        assertEquals("tool names in the protocol should be unique", documented.size, documented.toSet().size)
    }

    private fun call(name: String) = AgentToolCall(name, JSONObject())
}
