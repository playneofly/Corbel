package com.example.data.ai

import com.example.core.security.UrlSecurity
import com.example.domain.ai.AiChatRequest
import com.example.domain.ai.AiConversationTurn
import com.example.domain.ai.AiError
import com.example.domain.ai.AiException
import com.example.domain.ai.AiProvider
import com.example.domain.ai.AiStreamEvent
import com.example.domain.ai.AiToolCall
import com.example.domain.ai.TurnRole
import com.example.domain.model.ConnectionInfo
import com.example.domain.model.ModelInfo
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import com.example.domain.model.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OpenAI Chat Completions API adapter.
 * Also serves OpenAI-compatible endpoints (OpenRouter, local vLLM/Ollama/LM Studio, etc.)
 * with user-configured base URL and opt-in local HTTP allowance.
 */
class OpenAiProviderAdapter(
    private val httpClient: OkHttpClient,
    override val type: ProviderType = ProviderType.OPENAI
) : AiProvider {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): Result<ConnectionInfo> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        listModels(config, apiKey).map { models ->
            ConnectionInfo(
                latencyMs = System.currentTimeMillis() - start,
                detail = "${models.size} models"
            )
        }
    }

    override suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        if (type == ProviderType.OPENAI && apiKey.isBlank()) {
            return@withContext Result.failure(AiException(AiError.AuthError("Missing API key")))
        }
        val rawBase = config.baseUrl.ifBlank { type.defaultBaseUrl }
        val baseUrl = UrlSecurity.validateAndNormalizeBaseUrl(
            rawBase,
            allowHttpLocal = (type == ProviderType.OPENAI_COMPATIBLE && config.allowHttpLocal)
        ).getOrElse {
            return@withContext Result.failure(AiException(AiErrorClassifier.fromException(it)))
        }

        val modelsUrl = normalizeEndpoint(baseUrl, "/models")
        val builder = Request.Builder().url(modelsUrl).get()
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }

        try {
            httpClient.newCall(builder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        AiException(
                            AiErrorClassifier.fromHttp(
                                response.code,
                                body,
                                response.header("retry-after")
                            )
                        )
                    )
                }
                val parsed = json.parseToJsonElement(body)
                val array = when (parsed) {
                    is JsonObject -> parsed["data"]?.jsonArray ?: JsonArray(emptyList())
                    is JsonArray -> parsed
                    else -> JsonArray(emptyList())
                }
                val models = array.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: id
                    val owned = obj["owned_by"]?.jsonPrimitive?.contentOrNull
                    ModelInfo(id = id, displayName = name, ownedBy = owned)
                }.sortedBy { it.id.lowercase() }
                Result.success(models)
            }
        } catch (e: Exception) {
            Result.failure(AiException(AiErrorClassifier.fromException(e)))
        }
    }

    override fun streamChat(
        config: ProviderConfig,
        apiKey: String,
        request: AiChatRequest
    ): Flow<AiStreamEvent> = flow {
        if (type == ProviderType.OPENAI && apiKey.isBlank()) {
            emit(AiStreamEvent.Failed(AiError.AuthError("Missing API key")))
            return@flow
        }
        if (request.modelId.isBlank()) {
            emit(AiStreamEvent.Failed(AiError.InvalidResponse("Select or enter a model ID first.")))
            return@flow
        }
        val rawBase = config.baseUrl.ifBlank { type.defaultBaseUrl }
        val baseUrl = UrlSecurity.validateAndNormalizeBaseUrl(
            rawBase,
            allowHttpLocal = (type == ProviderType.OPENAI_COMPATIBLE && config.allowHttpLocal)
        ).getOrElse {
            emit(AiStreamEvent.Failed(AiErrorClassifier.fromException(it)))
            return@flow
        }

        val payload = buildRequestPayload(request).toString()
        val builder = Request.Builder()
            .url(normalizeEndpoint(baseUrl, "/chat/completions"))
            .header("accept", "text/event-stream")
            .post(payload.toRequestBody(jsonMediaType))
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }

        val call = httpClient.newCall(builder.build())
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string().orEmpty()
                    emit(
                        AiStreamEvent.Failed(
                            AiErrorClassifier.fromHttp(
                                response.code,
                                errBody,
                                response.header("retry-after")
                            )
                        )
                    )
                    return@flow
                }
                val source = response.body?.source() ?: run {
                    emit(AiStreamEvent.Failed(AiError.InvalidResponse("Empty response stream")))
                    return@flow
                }

                val accumulator = OpenAiStreamAccumulator(json)
                var failed: AiError? = null
                val ctx = currentCoroutineContext()

                var currentEvent: String? = null
                val dataLines = mutableListOf<String>()
                while (ctx.isActive && !source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> {
                            if (dataLines.isNotEmpty()) {
                                val ev = SseEvent(currentEvent, dataLines.joinToString("\n"))
                                dataLines.clear()
                                currentEvent = null
                                for (streamEvent in accumulator.consume(ev)) {
                                    emit(streamEvent)
                                    if (streamEvent is AiStreamEvent.Failed) {
                                        failed = streamEvent.error
                                    }
                                }
                                if (failed != null) return@flow
                            }
                        }
                        line.startsWith(":") -> Unit
                        line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> {
                            val value = line.removePrefix("data:")
                            dataLines.add(if (value.startsWith(" ")) value.drop(1) else value)
                        }
                    }
                }
                if (dataLines.isNotEmpty()) {
                    val ev = SseEvent(currentEvent, dataLines.joinToString("\n"))
                    for (streamEvent in accumulator.consume(ev)) {
                        emit(streamEvent)
                        if (streamEvent is AiStreamEvent.Failed) {
                            failed = streamEvent.error
                        }
                    }
                }
                if (!ctx.isActive) {
                    emit(AiStreamEvent.Failed(AiError.Cancelled()))
                } else if (failed == null) {
                    emit(accumulator.buildCompleted())
                }
            }
        } catch (e: Exception) {
            emit(AiStreamEvent.Failed(AiErrorClassifier.fromException(e)))
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildRequestPayload(request: AiChatRequest): JsonObject = buildJsonObject {
        put("model", request.modelId)
        put("stream", true)
        if (type == ProviderType.OPENAI) {
            put("stream_options", buildJsonObject { put("include_usage", true) })
        }
        put("messages", buildMessagesJson(request))
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                for (tool in request.tools) {
                    add(
                        buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parametersSchema)
                            })
                        }
                    )
                }
            })
        }
    }

    private fun buildMessagesJson(request: AiChatRequest): JsonArray = buildJsonArray {
        if (request.systemPrompt.isNotBlank()) {
            add(
                buildJsonObject {
                    put("role", "system")
                    put("content", request.systemPrompt)
                }
            )
        }
        for (turn in request.turns) {
            when (turn.role) {
                TurnRole.USER -> {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", turn.text)
                        }
                    )
                }
                TurnRole.ASSISTANT -> {
                    val sameFamily = turn.rawProviderType == ProviderType.OPENAI ||
                        turn.rawProviderType == ProviderType.OPENAI_COMPATIBLE
                    if (sameFamily && !turn.rawProviderPayloadJson.isNullOrBlank()) {
                        try {
                            add(json.parseToJsonElement(turn.rawProviderPayloadJson).jsonObject)
                            continue
                        } catch (_: Exception) {
                            // Fall through to structured rebuild
                        }
                    }
                    add(fallbackAssistantMessage(turn))
                }
                TurnRole.TOOL -> {
                    for (res in turn.toolResults) {
                        add(
                            buildJsonObject {
                                put("role", "tool")
                                put("tool_call_id", res.toolCallId)
                                put("content", res.content)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun fallbackAssistantMessage(turn: AiConversationTurn): JsonObject = buildJsonObject {
        put("role", "assistant")
        if (turn.text.isNotEmpty()) {
            put("content", turn.text)
        } else {
            put("content", JsonNull)
        }
        if (turn.toolCalls.isNotEmpty()) {
            put("tool_calls", buildJsonArray {
                for (tc in turn.toolCalls) {
                    add(
                        buildJsonObject {
                            put("id", tc.id)
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", tc.name)
                                put("arguments", tc.argumentsJson)
                            })
                        }
                    )
                }
            })
        }
    }

    private fun normalizeEndpoint(baseUrl: String, path: String): String {
        val clean = baseUrl.trimEnd('/')
        return if (clean.endsWith("/v1") || clean.contains("/v1/")) {
            "$clean$path"
        } else {
            "$clean/v1$path"
        }
    }
}

/**
 * Stateful SSE parser for OpenAI / OpenAI-compatible Chat Completions streams.
 */
internal class OpenAiStreamAccumulator(
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    private val fullText = StringBuilder()
    private val reasoningText = StringBuilder()
    private val toolIds = mutableMapOf<Int, String>()
    private val toolNames = mutableMapOf<Int, String>()
    private val toolArgs = mutableMapOf<Int, StringBuilder>()
    private var finishReason: String? = null
    private var inputTokens = 0
    private var outputTokens = 0
    private var toolEventsEmitted = false
    private val finalizedCalls = mutableListOf<AiToolCall>()

    fun consume(sse: SseEvent): List<AiStreamEvent> {
        val out = mutableListOf<AiStreamEvent>()
        val data = sse.data.trim()
        if (data.isEmpty()) return out
        if (data == "[DONE]") {
            finalizeToolCalls(out)
            return out
        }

        val root = try {
            json.parseToJsonElement(data).jsonObject
        } catch (_: Exception) {
            return out
        }

        root["error"]?.jsonObject?.let { errObj ->
            val msg = errObj["message"]?.jsonPrimitive?.contentOrNull ?: data
            out.add(AiStreamEvent.Failed(AiErrorClassifier.fromHttp(500, data)))
            return out
        }

        root["usage"]?.jsonObject?.let { usage ->
            inputTokens = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: inputTokens
            outputTokens = usage["completion_tokens"]?.jsonPrimitive?.intOrNull ?: outputTokens
            out.add(AiStreamEvent.Usage(TokenUsage(inputTokens, outputTokens)))
        }

        val choices = root["choices"]?.jsonArray ?: return out
        if (choices.isEmpty()) return out
        val choice = choices[0].jsonObject
        choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.let { finishReason = it }
        val delta = choice["delta"]?.jsonObject ?: return out

        delta["content"]?.jsonPrimitive?.contentOrNull?.let { text ->
            if (text.isNotEmpty()) {
                fullText.append(text)
                out.add(AiStreamEvent.TextDelta(text))
            }
        }
        delta["reasoning_content"]?.jsonPrimitive?.contentOrNull?.let { rc ->
            reasoningText.append(rc)
        }
        delta["tool_calls"]?.jsonArray?.forEach { elem ->
            val tcObj = elem.jsonObject
            val idx = tcObj["index"]?.jsonPrimitive?.intOrNull ?: 0
            tcObj["id"]?.jsonPrimitive?.contentOrNull?.let { id ->
                if (id.isNotEmpty()) toolIds[idx] = id
            }
            val fn = tcObj["function"]?.jsonObject
            fn?.get("name")?.jsonPrimitive?.contentOrNull?.let { name ->
                if (name.isNotEmpty()) {
                    toolNames[idx] = (toolNames[idx] ?: "") + name
                }
            }
            fn?.get("arguments")?.jsonPrimitive?.contentOrNull?.let { args ->
                toolArgs.getOrPut(idx) { StringBuilder() }.append(args)
            }
        }
        return out
    }

    private fun finalizeToolCalls(out: MutableList<AiStreamEvent>) {
        if (toolEventsEmitted) return
        toolEventsEmitted = true
        val indices = (toolIds.keys + toolNames.keys + toolArgs.keys).toSortedSet()
        for (idx in indices) {
            val name = toolNames[idx].orEmpty()
            if (name.isEmpty()) continue
            val id = toolIds[idx] ?: "call_$idx"
            val args = toolArgs[idx]?.toString().orEmpty().ifBlank { "{}" }
            val call = AiToolCall(id = id, name = name, argumentsJson = args)
            finalizedCalls.add(call)
            out.add(AiStreamEvent.ToolCallReady(call))
        }
    }

    fun buildCompleted(): AiStreamEvent.Completed {
        val dummy = mutableListOf<AiStreamEvent>()
        finalizeToolCalls(dummy)
        val rawAssistantMessage = buildJsonObject {
            put("role", "assistant")
            if (fullText.isNotEmpty()) {
                put("content", fullText.toString())
            } else {
                put("content", JsonNull)
            }
            if (reasoningText.isNotEmpty()) {
                put("reasoning_content", reasoningText.toString())
            }
            if (finalizedCalls.isNotEmpty()) {
                put("tool_calls", buildJsonArray {
                    for (tc in finalizedCalls) {
                        add(
                            buildJsonObject {
                                put("id", tc.id)
                                put("type", "function")
                                put("function", buildJsonObject {
                                    put("name", tc.name)
                                    put("arguments", tc.argumentsJson)
                                })
                            }
                        )
                    }
                })
            }
        }
        return AiStreamEvent.Completed(
            fullText = fullText.toString(),
            toolCalls = finalizedCalls.toList(),
            rawProviderPayloadJson = rawAssistantMessage.toString(),
            stopReason = finishReason,
            usage = TokenUsage(inputTokens, outputTokens)
        )
    }
}
