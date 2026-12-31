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
import kotlinx.serialization.json.JsonElement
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
 * Anthropic Messages API adapter.
 * Preserves full content blocks (including thinking, redacted_thinking, tool_use, text)
 * inside rawProviderPayloadJson so opaque fields are returned verbatim during tool loops.
 */
class AnthropicProviderAdapter(
    private val httpClient: OkHttpClient
) : AiProvider {
    override val type: ProviderType = ProviderType.ANTHROPIC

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
        if (apiKey.isBlank()) {
            return@withContext Result.failure(AiException(AiError.AuthError("Missing API key")))
        }
        val baseUrl = UrlSecurity.validateAndNormalizeBaseUrl(
            config.baseUrl.ifBlank { type.defaultBaseUrl },
            allowHttpLocal = false
        ).getOrElse { return@withContext Result.failure(AiException(AiErrorClassifier.fromException(it))) }

        val request = Request.Builder()
            .url("$baseUrl/v1/models?limit=100")
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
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
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"]?.jsonArray ?: JsonArray(emptyList())
                val models = data.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val display = obj["display_name"]?.jsonPrimitive?.contentOrNull ?: id
                    ModelInfo(id = id, displayName = display, ownedBy = "Anthropic")
                }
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
        if (apiKey.isBlank()) {
            emit(AiStreamEvent.Failed(AiError.AuthError("Missing API key")))
            return@flow
        }
        if (request.modelId.isBlank()) {
            emit(AiStreamEvent.Failed(AiError.InvalidResponse("Select or enter a model ID first.")))
            return@flow
        }
        val baseUrl = UrlSecurity.validateAndNormalizeBaseUrl(
            config.baseUrl.ifBlank { type.defaultBaseUrl },
            allowHttpLocal = false
        ).getOrElse {
            emit(AiStreamEvent.Failed(AiErrorClassifier.fromException(it)))
            return@flow
        }

        val payload = buildRequestPayload(request).toString()
        val httpRequest = Request.Builder()
            .url("$baseUrl/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("accept", "text/event-stream")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val call = httpClient.newCall(httpRequest)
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
                val source = response.body?.source()
                    ?: run {
                        emit(AiStreamEvent.Failed(AiError.InvalidResponse("Empty response stream")))
                        return@flow
                    }

                val accumulator = AnthropicStreamAccumulator(json)
                var streamError: AiError? = null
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
                                        streamError = streamEvent.error
                                    }
                                }
                                if (streamError != null) return@flow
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
                            streamError = streamEvent.error
                        }
                    }
                }
                if (!ctx.isActive) {
                    emit(AiStreamEvent.Failed(AiError.Cancelled()))
                } else if (streamError == null) {
                    emit(accumulator.buildCompleted())
                }
            }
        } catch (e: Exception) {
            emit(AiStreamEvent.Failed(AiErrorClassifier.fromException(e)))
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildRequestPayload(request: AiChatRequest): JsonObject = buildJsonObject {
        put("model", request.modelId)
        put("max_tokens", request.maxOutputTokens)
        put("stream", true)
        if (request.systemPrompt.isNotBlank()) {
            put("system", request.systemPrompt)
        }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                for (tool in request.tools) {
                    add(
                        buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("input_schema", tool.parametersSchema)
                        }
                    )
                }
            })
        }
        put("messages", buildMessagesJson(request.turns))
    }

    private fun buildMessagesJson(turns: List<AiConversationTurn>): JsonArray = buildJsonArray {
        for (turn in turns) {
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
                    val contentArray = if (
                        turn.rawProviderType == ProviderType.ANTHROPIC &&
                        !turn.rawProviderPayloadJson.isNullOrBlank()
                    ) {
                        try {
                            json.parseToJsonElement(turn.rawProviderPayloadJson).jsonArray
                        } catch (_: Exception) {
                            fallbackAssistantBlocks(turn)
                        }
                    } else {
                        fallbackAssistantBlocks(turn)
                    }
                    if (contentArray.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                put("role", "assistant")
                                put("content", contentArray)
                            }
                        )
                    }
                }
                TurnRole.TOOL -> {
                    val blocks = buildJsonArray {
                        for (res in turn.toolResults) {
                            add(
                                buildJsonObject {
                                    put("type", "tool_result")
                                    put("tool_use_id", res.toolCallId)
                                    put("content", res.content)
                                    if (res.isError) put("is_error", true)
                                }
                            )
                        }
                    }
                    if (blocks.isNotEmpty()) {
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put("content", blocks)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun fallbackAssistantBlocks(turn: AiConversationTurn): JsonArray = buildJsonArray {
        if (turn.text.isNotEmpty()) {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", turn.text)
                }
            )
        }
        for (tc in turn.toolCalls) {
            val parsedInput: JsonElement = try {
                json.parseToJsonElement(tc.argumentsJson)
            } catch (_: Exception) {
                buildJsonObject { }
            }
            add(
                buildJsonObject {
                    put("type", "tool_use")
                    put("id", tc.id)
                    put("name", tc.name)
                    put("input", parsedInput)
                }
            )
        }
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
    }
}

/**
 * Stateful SSE parser for Anthropic Messages streams.
 * Exposed as internal so unit tests can verify exact block & opaque thinking round-tripping.
 */
internal class AnthropicStreamAccumulator(
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    private val fullText = StringBuilder()
    private val toolCalls = mutableListOf<AiToolCall>()
    private val blockOrder = mutableListOf<Int>()
    private val blockTypes = mutableMapOf<Int, String>()
    private val textBuilders = mutableMapOf<Int, StringBuilder>()
    private val jsonArgBuilders = mutableMapOf<Int, StringBuilder>()
    private val rawBlocks = mutableMapOf<Int, JsonObject>()
    private var inputTokens = 0
    private var outputTokens = 0
    private var stopReason: String? = null

    fun consume(sse: SseEvent): List<AiStreamEvent> {
        val out = mutableListOf<AiStreamEvent>()
        val data = sse.data.trim()
        if (data.isEmpty() || data == "[DONE]") return out

        val obj = try {
            json.parseToJsonElement(data).jsonObject
        } catch (_: Exception) {
            return out
        }

        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: sse.event ?: return out
        when (type) {
            "message_start" -> {
                val usage = obj["message"]?.jsonObject?.get("usage")?.jsonObject
                usage?.get("input_tokens")?.jsonPrimitive?.intOrNull?.let { inputTokens = it }
            }
            "content_block_start" -> {
                val idx = obj["index"]?.jsonPrimitive?.intOrNull ?: return out
                val block = obj["content_block"]?.jsonObject ?: return out
                val blockType = block["type"]?.jsonPrimitive?.contentOrNull ?: return out
                if (!blockOrder.contains(idx)) blockOrder.add(idx)
                blockTypes[idx] = blockType
                rawBlocks[idx] = block
                if (blockType == "text" || blockType == "thinking") {
                    val initial = block[if (blockType == "text") "text" else "thinking"]
                        ?.jsonPrimitive?.contentOrNull.orEmpty()
                    textBuilders[idx] = StringBuilder(initial)
                    if (blockType == "text" && initial.isNotEmpty()) {
                        fullText.append(initial)
                        out.add(AiStreamEvent.TextDelta(initial))
                    }
                } else if (blockType == "tool_use") {
                    jsonArgBuilders[idx] = StringBuilder()
                }
            }
            "content_block_delta" -> {
                val idx = obj["index"]?.jsonPrimitive?.intOrNull ?: return out
                val delta = obj["delta"]?.jsonObject ?: return out
                val deltaType = delta["type"]?.jsonPrimitive?.contentOrNull ?: return out
                when (deltaType) {
                    "text_delta" -> {
                        val text = delta["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (text.isNotEmpty()) {
                            textBuilders.getOrPut(idx) { StringBuilder() }.append(text)
                            fullText.append(text)
                            out.add(AiStreamEvent.TextDelta(text))
                        }
                    }
                    "thinking_delta" -> {
                        val thinking = delta["thinking"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        textBuilders.getOrPut(idx) { StringBuilder() }.append(thinking)
                    }
                    "signature_delta" -> {
                        val sig = delta["signature"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val existing = rawBlocks[idx]?.toMutableMap() ?: mutableMapOf()
                        val prevSig = (existing["signature"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        existing["signature"] = JsonPrimitive(prevSig + sig)
                        rawBlocks[idx] = JsonObject(existing)
                    }
                    "input_json_delta" -> {
                        val partial = delta["partial_json"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        jsonArgBuilders.getOrPut(idx) { StringBuilder() }.append(partial)
                    }
                }
            }
            "content_block_stop" -> {
                val idx = obj["index"]?.jsonPrimitive?.intOrNull ?: return out
                val blockType = blockTypes[idx]
                if (blockType == "tool_use") {
                    val base = rawBlocks[idx] ?: return out
                    val id = base["id"]?.jsonPrimitive?.contentOrNull ?: "tool_$idx"
                    val name = base["name"]?.jsonPrimitive?.contentOrNull ?: return out
                    val argsRaw = jsonArgBuilders[idx]?.toString().orEmpty().ifBlank { "{}" }
                    val tc = AiToolCall(id = id, name = name, argumentsJson = argsRaw)
                    toolCalls.add(tc)
                    out.add(AiStreamEvent.ToolCallReady(tc))
                    val parsedInput = try {
                        json.parseToJsonElement(argsRaw)
                    } catch (_: Exception) {
                        buildJsonObject { }
                    }
                    val updated = base.toMutableMap()
                    updated["input"] = parsedInput
                    rawBlocks[idx] = JsonObject(updated)
                } else if (blockType == "text") {
                    val updated = (rawBlocks[idx] ?: buildJsonObject { }).toMutableMap()
                    updated["type"] = JsonPrimitive("text")
                    updated["text"] = JsonPrimitive(textBuilders[idx]?.toString().orEmpty())
                    rawBlocks[idx] = JsonObject(updated)
                } else if (blockType == "thinking") {
                    val updated = (rawBlocks[idx] ?: buildJsonObject { }).toMutableMap()
                    updated["type"] = JsonPrimitive("thinking")
                    updated["thinking"] = JsonPrimitive(textBuilders[idx]?.toString().orEmpty())
                    rawBlocks[idx] = JsonObject(updated)
                }
            }
            "message_delta" -> {
                val delta = obj["delta"]?.jsonObject
                delta?.get("stop_reason")?.jsonPrimitive?.contentOrNull?.let { stopReason = it }
                val usage = obj["usage"]?.jsonObject
                usage?.get("output_tokens")?.jsonPrimitive?.intOrNull?.let { outputTokens = it }
                out.add(AiStreamEvent.Usage(TokenUsage(inputTokens, outputTokens)))
            }
            "error" -> {
                val errObj = obj["error"]?.jsonObject
                val msg = errObj?.get("message")?.jsonPrimitive?.contentOrNull ?: data
                val errType = errObj?.get("type")?.jsonPrimitive?.contentOrNull.orEmpty()
                val err = when {
                    errType.contains("overloaded") -> AiError.Overloaded(msg)
                    errType.contains("rate_limit") -> AiError.RateLimited(msg)
                    errType.contains("authentication") -> AiError.AuthError(msg)
                    else -> AiErrorClassifier.fromHttp(500, data)
                }
                out.add(AiStreamEvent.Failed(err))
            }
        }
        return out
    }

    fun buildCompleted(): AiStreamEvent.Completed {
        val rawArray = buildJsonArray {
            for (idx in blockOrder.sorted()) {
                rawBlocks[idx]?.let { add(it) }
            }
        }
        return AiStreamEvent.Completed(
            fullText = fullText.toString(),
            toolCalls = toolCalls.toList(),
            rawProviderPayloadJson = if (rawArray.isNotEmpty()) rawArray.toString() else null,
            stopReason = stopReason,
            usage = TokenUsage(inputTokens, outputTokens)
        )
    }
}
