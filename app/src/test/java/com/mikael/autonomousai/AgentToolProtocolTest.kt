package com.mikael.autonomousai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolProtocolTest {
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
    fun onlyGitHubWritesRequireApproval() {
        val write = AgentToolCall("github_write_file", org.json.JSONObject())
        val issue = AgentToolCall("github_create_issue", org.json.JSONObject())
        val read = AgentToolCall("github_get_file", org.json.JSONObject())
        val merge = AgentToolCall("github_merge_pull_request", org.json.JSONObject())
        val delete = AgentToolCall("github_delete_branch", org.json.JSONObject())
        val dispatch = AgentToolCall("github_dispatch_workflow", org.json.JSONObject())
        val createRepo = AgentToolCall("github_create_repository", org.json.JSONObject())

        assertTrue(AgentToolProtocol.requiresApproval(write))
        assertTrue(AgentToolProtocol.requiresApproval(issue))
        assertTrue(AgentToolProtocol.requiresApproval(merge))
        assertTrue(AgentToolProtocol.requiresApproval(delete))
        assertTrue(AgentToolProtocol.requiresApproval(dispatch))
        assertTrue(AgentToolProtocol.requiresApproval(createRepo))
        assertEquals(false, AgentToolProtocol.requiresApproval(read))
    }
}
