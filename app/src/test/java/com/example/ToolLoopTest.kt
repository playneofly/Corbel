package com.example

import com.example.data.files.ProjectFileManager
import com.example.domain.ai.AiChatRequest
import com.example.domain.ai.AiConversationTurn
import com.example.domain.ai.AiProvider
import com.example.domain.ai.AiStreamEvent
import com.example.domain.ai.AiToolCall
import com.example.domain.ai.AiToolLoopUseCase
import com.example.domain.ai.ToolLoopEvent
import com.example.domain.ai.TurnRole
import com.example.domain.model.ConnectionInfo
import com.example.domain.model.HistoryEntry
import com.example.domain.model.ModelInfo
import com.example.domain.model.PendingChangeType
import com.example.domain.model.PendingFileChange
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ToolLoopTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ScriptedAiProvider(
        override val type: ProviderType = ProviderType.ANTHROPIC,
        private val script: (Int, AiChatRequest) -> AiStreamEvent.Completed
    ) : AiProvider {
        var callCount = 0
        val capturedRequests = mutableListOf<AiChatRequest>()

        override suspend fun testConnection(config: ProviderConfig, apiKey: String) =
            Result.success(ConnectionInfo(10))

        override suspend fun listModels(config: ProviderConfig, apiKey: String) =
            Result.success(emptyList<ModelInfo>())

        override fun streamChat(
            config: ProviderConfig,
            apiKey: String,
            request: AiChatRequest
        ): Flow<AiStreamEvent> {
            capturedRequests.add(request)
            val result = script(++callCount, request)
            return flowOf(result)
        }
    }

    private fun testConfig() = ProviderConfig(
        id = "anthropic",
        type = ProviderType.ANTHROPIC,
        displayName = "Anthropic",
        baseUrl = "https://api.anthropic.com",
        selectedModel = "test-model",
        hasApiKey = true
    )

    @Test
    fun readOnlyToolsRunAutomaticallyAndOpaqueBlocksRoundTrip() = runTest {
        val fm = ProjectFileManager(tempFolder.newFolder("projects"))
        fm.writeFile("demo", "hello.kt", "fun greet() = \"hi\"\n")
        val history = mutableListOf<HistoryEntry>()
        val loop = AiToolLoopUseCase(fm) { history.add(it) }

        val opaquePayload = """[{"type":"thinking","thinking":"inspect","signature":"sig_xyz"}]"""
        val provider = ScriptedAiProvider { idx, _ ->
            if (idx == 1) {
                AiStreamEvent.Completed(
                    fullText = "",
                    toolCalls = listOf(
                        AiToolCall("c1", "read_file", """{"path":"hello.kt"}""")
                    ),
                    rawProviderPayloadJson = opaquePayload
                )
            } else {
                AiStreamEvent.Completed(
                    fullText = "Done inspecting.",
                    toolCalls = emptyList(),
                    rawProviderPayloadJson = null
                )
            }
        }

        val events = mutableListOf<ToolLoopEvent>()
        var approvalAsked = false
        loop.run(
            provider = provider,
            config = testConfig(),
            apiKey = "key",
            projectId = "p1",
            projectRootDir = "demo",
            modelId = "test-model",
            systemPrompt = "sys",
            initialTurns = listOf(AiConversationTurn(TurnRole.USER, "Check hello.kt")),
            onEvent = { events.add(it) },
            awaitApproval = {
                approvalAsked = true
                false
            }
        )

        assertFalse(approvalAsked)
        assertEquals(2, provider.callCount)
        assertTrue(history.isEmpty())
        val secondReqTurns = provider.capturedRequests[1].turns
        val assistantTurn = secondReqTurns.first { it.role == TurnRole.ASSISTANT }
        assertEquals(opaquePayload, assistantTurn.rawProviderPayloadJson)
        val toolTurn = secondReqTurns.first { it.role == TurnRole.TOOL }
        assertTrue(toolTurn.toolResults[0].content.contains("fun greet"))
    }

    @Test
    fun writeFileAppliesOnlyAfterApprovalAndLogsHistory() = runTest {
        val fm = ProjectFileManager(tempFolder.newFolder("projects"))
        val history = mutableListOf<HistoryEntry>()
        val loop = AiToolLoopUseCase(fm) { history.add(it) }

        val provider = ScriptedAiProvider { idx, _ ->
            if (idx == 1) {
                AiStreamEvent.Completed(
                    fullText = "",
                    toolCalls = listOf(
                        AiToolCall("w1", "write_file", """{"path":"a.txt","content":"alpha\n"}""")
                    ),
                    rawProviderPayloadJson = null
                )
            } else {
                AiStreamEvent.Completed(fullText = "ok", toolCalls = emptyList(), rawProviderPayloadJson = null)
            }
        }

        val seenChanges = mutableListOf<PendingFileChange>()
        loop.run(
            provider = provider,
            config = testConfig(),
            apiKey = "key",
            projectId = "p1",
            projectRootDir = "demo",
            modelId = "test-model",
            systemPrompt = "sys",
            initialTurns = listOf(AiConversationTurn(TurnRole.USER, "Create a.txt")),
            onEvent = {},
            awaitApproval = { pending ->
                seenChanges.add(pending)
                // File must NOT exist on disk before approval
                assertFalse(fm.fileExists("demo", "a.txt"))
                true
            }
        )

        assertEquals(1, seenChanges.size)
        assertEquals(PendingChangeType.CREATE, seenChanges[0].type)
        assertEquals("alpha\n", fm.readFile("demo", "a.txt"))
        assertEquals(1, history.size)
        assertEquals("a.txt", history[0].path)
    }

    @Test
    fun rejectedWriteAndDeleteLeaveFilesystemUntouched() = runTest {
        val fm = ProjectFileManager(tempFolder.newFolder("projects"))
        fm.writeFile("demo", "keep.txt", "original")
        val history = mutableListOf<HistoryEntry>()
        val loop = AiToolLoopUseCase(fm) { history.add(it) }

        val provider = ScriptedAiProvider { idx, _ ->
            if (idx == 1) {
                AiStreamEvent.Completed(
                    fullText = "",
                    toolCalls = listOf(
                        AiToolCall("w1", "edit_file", """{"path":"keep.txt","old_text":"original","new_text":"changed"}"""),
                        AiToolCall("d1", "delete_file", """{"path":"keep.txt"}""")
                    ),
                    rawProviderPayloadJson = null
                )
            } else {
                AiStreamEvent.Completed(fullText = "Understood.", toolCalls = emptyList(), rawProviderPayloadJson = null)
            }
        }

        loop.run(
            provider = provider,
            config = testConfig(),
            apiKey = "key",
            projectId = "p1",
            projectRootDir = "demo",
            modelId = "test-model",
            systemPrompt = "sys",
            initialTurns = listOf(AiConversationTurn(TurnRole.USER, "Change and delete")),
            onEvent = {},
            awaitApproval = { false } // Reject both
        )

        assertEquals("original", fm.readFile("demo", "keep.txt"))
        assertTrue(history.isEmpty())
        val toolResults = provider.capturedRequests[1].turns.first { it.role == TurnRole.TOOL }.toolResults
        assertTrue(toolResults[0].content.contains("rejected_by_user"))
        assertTrue(toolResults[1].content.contains("rejected_by_user"))
    }

    @Test
    fun toolLoopStopsAtFifteenIterations() = runTest {
        val fm = ProjectFileManager(tempFolder.newFolder("projects"))
        val loop = AiToolLoopUseCase(fm) {}

        val provider = ScriptedAiProvider { idx, _ ->
            AiStreamEvent.Completed(
                fullText = "",
                toolCalls = listOf(AiToolCall("c_$idx", "list_files", "{}")),
                rawProviderPayloadJson = null
            )
        }

        val events = mutableListOf<ToolLoopEvent>()
        loop.run(
            provider = provider,
            config = testConfig(),
            apiKey = "key",
            projectId = "p1",
            projectRootDir = "demo",
            modelId = "test-model",
            systemPrompt = "sys",
            initialTurns = listOf(AiConversationTurn(TurnRole.USER, "Loop forever")),
            onEvent = { events.add(it) },
            awaitApproval = { true }
        )

        assertEquals(15, provider.callCount)
        assertTrue(events.any { it is ToolLoopEvent.IterationLimitReached && it.limit == 15 })
    }
}
