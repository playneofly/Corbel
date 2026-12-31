package com.example.domain.ai

import com.example.core.diff.UnifiedDiff
import com.example.data.files.PathTraversalException
import com.example.data.files.ProjectFileManager
import com.example.domain.model.ChangeAction
import com.example.domain.model.ChangeSource
import com.example.domain.model.HistoryEntry
import com.example.domain.model.PendingChangeType
import com.example.domain.model.PendingFileChange
import com.example.domain.model.ProviderConfig
import com.example.domain.model.TokenUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

sealed interface ToolLoopEvent {
    data class AssistantMessageStarted(val messageId: String, val iteration: Int) : ToolLoopEvent
    data class AssistantTextDelta(val messageId: String, val delta: String) : ToolLoopEvent
    data class AssistantToolCallDetected(val messageId: String, val toolCall: AiToolCall) : ToolLoopEvent
    data class ToolStatusChanged(
        val messageId: String,
        val toolCallId: String,
        val status: String,
        val summary: String?
    ) : ToolLoopEvent
    data class AssistantMessageCompleted(
        val messageId: String,
        val fullText: String,
        val toolCalls: List<AiToolCall>,
        val rawProviderPayloadJson: String?,
        val usage: TokenUsage?
    ) : ToolLoopEvent
    data class ToolTurnCompleted(
        val turn: AiConversationTurn
    ) : ToolLoopEvent
    data class IterationLimitReached(val limit: Int) : ToolLoopEvent
    data class Failed(val messageId: String?, val error: AiError) : ToolLoopEvent
}

/**
 * Executes the multi-turn AI tool loop with a hard cap of [MAX_ITERATIONS] (15).
 * Read-only tools run immediately; write_file, edit_file, and delete_file suspend on
 * [awaitApproval] so writes always render as a diff and apply only after user approval.
 */
class AiToolLoopUseCase(
    private val fileManager: ProjectFileManager,
    private val onRecordHistory: suspend (HistoryEntry) -> Unit
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun run(
        provider: AiProvider,
        config: ProviderConfig,
        apiKey: String,
        projectId: String,
        projectRootDir: String,
        modelId: String,
        systemPrompt: String,
        initialTurns: List<AiConversationTurn>,
        onEvent: suspend (ToolLoopEvent) -> Unit,
        awaitApproval: suspend (PendingFileChange) -> Boolean
    ) {
        val conversation = initialTurns.toMutableList()
        var iteration = 0

        while (iteration < MAX_ITERATIONS) {
            if (!currentCoroutineContext().isActive) {
                onEvent(ToolLoopEvent.Failed(null, AiError.Cancelled()))
                return
            }
            iteration++
            val messageId = UUID.randomUUID().toString()
            onEvent(ToolLoopEvent.AssistantMessageStarted(messageId, iteration))

            val request = AiChatRequest(
                modelId = modelId,
                systemPrompt = systemPrompt,
                turns = conversation.toList(),
                tools = CorbelToolDefinitions.all
            )

            var completed: AiStreamEvent.Completed? = null
            var failed: AiError? = null

            try {
                provider.streamChat(config, apiKey, request).collect { event ->
                    when (event) {
                        is AiStreamEvent.TextDelta -> {
                            onEvent(ToolLoopEvent.AssistantTextDelta(messageId, event.delta))
                        }
                        is AiStreamEvent.ToolCallReady -> {
                            onEvent(ToolLoopEvent.AssistantToolCallDetected(messageId, event.toolCall))
                        }
                        is AiStreamEvent.Usage -> Unit
                        is AiStreamEvent.Completed -> {
                            completed = event
                        }
                        is AiStreamEvent.Failed -> {
                            failed = event.error
                        }
                    }
                }
            } catch (e: CancellationException) {
                onEvent(ToolLoopEvent.Failed(messageId, AiError.Cancelled()))
                throw e
            }

            failed?.let { err ->
                onEvent(ToolLoopEvent.Failed(messageId, err))
                return
            }

            val done = completed ?: run {
                onEvent(ToolLoopEvent.Failed(messageId, AiError.InvalidResponse("Stream ended unexpectedly")))
                return
            }

            onEvent(
                ToolLoopEvent.AssistantMessageCompleted(
                    messageId = messageId,
                    fullText = done.fullText,
                    toolCalls = done.toolCalls,
                    rawProviderPayloadJson = done.rawProviderPayloadJson,
                    usage = done.usage
                )
            )

            conversation.add(
                AiConversationTurn(
                    role = TurnRole.ASSISTANT,
                    text = done.fullText,
                    toolCalls = done.toolCalls,
                    rawProviderPayloadJson = done.rawProviderPayloadJson,
                    rawProviderType = provider.type
                )
            )

            if (done.toolCalls.isEmpty()) {
                return
            }

            val toolResults = mutableListOf<AiToolResult>()
            for (call in done.toolCalls) {
                if (!currentCoroutineContext().isActive) {
                    onEvent(ToolLoopEvent.Failed(messageId, AiError.Cancelled()))
                    return
                }
                onEvent(ToolLoopEvent.ToolStatusChanged(messageId, call.id, "running", null))
                val (result, status, summary) = executeSingleTool(
                    projectId = projectId,
                    projectRootDir = projectRootDir,
                    call = call,
                    awaitApproval = awaitApproval
                )
                onEvent(ToolLoopEvent.ToolStatusChanged(messageId, call.id, status, summary))
                toolResults.add(result)
            }

            val toolTurn = AiConversationTurn(
                role = TurnRole.TOOL,
                toolResults = toolResults
            )
            conversation.add(toolTurn)
            onEvent(ToolLoopEvent.ToolTurnCompleted(toolTurn))
        }

        onEvent(ToolLoopEvent.IterationLimitReached(MAX_ITERATIONS))
    }

    private suspend fun executeSingleTool(
        projectId: String,
        projectRootDir: String,
        call: AiToolCall,
        awaitApproval: suspend (PendingFileChange) -> Boolean
    ): Triple<AiToolResult, String, String> {
        val args = try {
            json.parseToJsonElement(call.argumentsJson).jsonObject
        } catch (e: Exception) {
            return Triple(
                AiToolResult(call.id, call.name, errorJson("Invalid JSON arguments: ${e.message}"), true),
                "error",
                "Invalid JSON arguments"
            )
        }

        return try {
            when (call.name) {
                CorbelToolDefinitions.LIST_FILES -> {
                    val relDir = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val recursive = args["recursive"]?.jsonPrimitive?.booleanOrNull ?: true
                    val nodes = fileManager.listFiles(projectRootDir, relDir, recursive)
                    val payload = buildJsonObject {
                        put("count", nodes.size)
                        put("entries", buildJsonArray {
                            for (n in nodes.take(300)) {
                                add(buildJsonObject {
                                    put("path", n.path)
                                    put("type", if (n.isDirectory) "dir" else "file")
                                    if (!n.isDirectory) put("size_bytes", n.sizeBytes)
                                })
                            }
                        })
                    }.toString()
                    Triple(AiToolResult(call.id, call.name, payload), "done", "${nodes.size} items")
                }

                CorbelToolDefinitions.READ_FILE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'path' parameter")
                    val startLine = args["start_line"]?.jsonPrimitive?.intOrNull
                    val endLine = args["end_line"]?.jsonPrimitive?.intOrNull
                    val content = fileManager.readFileLines(projectRootDir, path, startLine, endLine)
                    val payload = buildJsonObject {
                        put("path", path)
                        put("content", content)
                    }.toString()
                    Triple(AiToolResult(call.id, call.name, payload), "done", "Read $path")
                }

                CorbelToolDefinitions.SEARCH -> {
                    val query = args["query"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'query' parameter")
                    val relDir = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val caseSensitive = args["case_sensitive"]?.jsonPrimitive?.booleanOrNull ?: false
                    val matches = fileManager.search(projectRootDir, query, relDir, caseSensitive)
                    val payload = buildJsonObject {
                        put("query", query)
                        put("count", matches.size)
                        put("matches", buildJsonArray {
                            for (m in matches) {
                                add(buildJsonObject {
                                    put("path", m.path)
                                    put("line", m.lineNumber)
                                    put("text", m.lineContent)
                                })
                            }
                        })
                    }.toString()
                    Triple(AiToolResult(call.id, call.name, payload), "done", "${matches.size} match(es)")
                }

                CorbelToolDefinitions.WRITE_FILE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'path' parameter")
                    val newContent = args["content"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'content' parameter")
                    val before = fileManager.readFileOrNull(projectRootDir, path)
                    val diff = UnifiedDiff.compute(path, before, newContent)
                    val pending = PendingFileChange(
                        toolCallId = call.id,
                        type = if (before == null) PendingChangeType.CREATE else PendingChangeType.EDIT,
                        path = path,
                        beforeContent = before,
                        afterContent = newContent,
                        diffLines = diff.lines,
                        unifiedDiff = diff.unifiedText,
                        additions = diff.additions,
                        deletions = diff.deletions
                    )
                    val approved = awaitApproval(pending)
                    if (!approved) {
                        val rejectedPayload = buildJsonObject {
                            put("status", "rejected_by_user")
                            put("path", path)
                            put("message", "User rejected this file write. Do not assume it was applied.")
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, rejectedPayload), "rejected", "Rejected $path")
                    } else {
                        val savedRel = fileManager.writeFile(projectRootDir, path, newContent)
                        onRecordHistory(
                            HistoryEntry(
                                id = UUID.randomUUID().toString(),
                                projectId = projectId,
                                path = savedRel,
                                action = if (before == null) ChangeAction.CREATE else ChangeAction.EDIT,
                                source = ChangeSource.AI,
                                summary = if (before == null) "Created $savedRel" else "Updated $savedRel",
                                beforeContent = before,
                                afterContent = newContent,
                                unifiedDiff = diff.unifiedText,
                                additions = diff.additions,
                                deletions = diff.deletions
                            )
                        )
                        val okPayload = buildJsonObject {
                            put("status", "applied")
                            put("path", savedRel)
                            put("additions", diff.additions)
                            put("deletions", diff.deletions)
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, okPayload), "done", "Applied +${diff.additions}/-${diff.deletions}")
                    }
                }

                CorbelToolDefinitions.EDIT_FILE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'path' parameter")
                    val oldText = args["old_text"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'old_text' parameter")
                    val newText = args["new_text"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'new_text' parameter")
                    val current = fileManager.readFile(projectRootDir, path)
                    val updated = fileManager.computeEditReplacement(current, oldText, newText)
                        .getOrElse { return errorTriple(call, it.message ?: "Edit failed") }
                    val diff = UnifiedDiff.compute(path, current, updated)
                    val pending = PendingFileChange(
                        toolCallId = call.id,
                        type = PendingChangeType.EDIT,
                        path = path,
                        beforeContent = current,
                        afterContent = updated,
                        diffLines = diff.lines,
                        unifiedDiff = diff.unifiedText,
                        additions = diff.additions,
                        deletions = diff.deletions
                    )
                    val approved = awaitApproval(pending)
                    if (!approved) {
                        val rejectedPayload = buildJsonObject {
                            put("status", "rejected_by_user")
                            put("path", path)
                            put("message", "User rejected this edit. Do not assume it was applied.")
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, rejectedPayload), "rejected", "Rejected $path")
                    } else {
                        val savedRel = fileManager.writeFile(projectRootDir, path, updated)
                        onRecordHistory(
                            HistoryEntry(
                                id = UUID.randomUUID().toString(),
                                projectId = projectId,
                                path = savedRel,
                                action = ChangeAction.EDIT,
                                source = ChangeSource.AI,
                                summary = "Edited $savedRel",
                                beforeContent = current,
                                afterContent = updated,
                                unifiedDiff = diff.unifiedText,
                                additions = diff.additions,
                                deletions = diff.deletions
                            )
                        )
                        val okPayload = buildJsonObject {
                            put("status", "applied")
                            put("path", savedRel)
                            put("additions", diff.additions)
                            put("deletions", diff.deletions)
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, okPayload), "done", "Applied +${diff.additions}/-${diff.deletions}")
                    }
                }

                CorbelToolDefinitions.DELETE_FILE -> {
                    val path = args["path"]?.jsonPrimitive?.contentOrNull
                        ?: return errorTriple(call, "Missing required 'path' parameter")
                    val before = fileManager.readFileOrNull(projectRootDir, path)
                    if (!fileManager.fileExists(projectRootDir, path)) {
                        return errorTriple(call, "File not found: $path")
                    }
                    val diff = UnifiedDiff.compute(path, before ?: "", null)
                    val pending = PendingFileChange(
                        toolCallId = call.id,
                        type = PendingChangeType.DELETE,
                        path = path,
                        beforeContent = before,
                        afterContent = null,
                        diffLines = diff.lines,
                        unifiedDiff = diff.unifiedText,
                        additions = 0,
                        deletions = diff.deletions
                    )
                    val approved = awaitApproval(pending)
                    if (!approved) {
                        val rejectedPayload = buildJsonObject {
                            put("status", "rejected_by_user")
                            put("path", path)
                            put("message", "User cancelled deletion of $path.")
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, rejectedPayload), "rejected", "Kept $path")
                    } else {
                        fileManager.delete(projectRootDir, path)
                        onRecordHistory(
                            HistoryEntry(
                                id = UUID.randomUUID().toString(),
                                projectId = projectId,
                                path = path,
                                action = ChangeAction.DELETE,
                                source = ChangeSource.AI,
                                summary = "Deleted $path",
                                beforeContent = before,
                                afterContent = null,
                                unifiedDiff = diff.unifiedText,
                                additions = 0,
                                deletions = diff.deletions
                            )
                        )
                        val okPayload = buildJsonObject {
                            put("status", "deleted")
                            put("path", path)
                        }.toString()
                        Triple(AiToolResult(call.id, call.name, okPayload), "done", "Deleted $path")
                    }
                }

                else -> errorTriple(call, "Unknown tool: ${call.name}")
            }
        } catch (e: PathTraversalException) {
            errorTriple(call, "Rejected unsafe path: ${e.message}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorTriple(call, e.message ?: "Tool execution failed")
        }
    }

    private fun errorTriple(call: AiToolCall, message: String): Triple<AiToolResult, String, String> =
        Triple(AiToolResult(call.id, call.name, errorJson(message), isError = true), "error", message)

    private fun errorJson(message: String): String =
        buildJsonObject { put("error", message) }.toString()

    companion object {
        const val MAX_ITERATIONS = 15
    }
}
