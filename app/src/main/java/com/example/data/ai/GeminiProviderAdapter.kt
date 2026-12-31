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
import kotlinx.serialization.json.booleanOrNull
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
 * Google Gemini REST API adapter (BYOK only via x-goog-api-key header — never in URL query strings).
 * Preserves full candidate content.parts JSON (including thought, thoughtSignature, functionCall)
 * so opaque blocks are returned verbatim during multi-turn tool loops.
 */
class GeminiProviderAdapter(
    private val httpClient: OkHttpClient
) : AiProvider {
    override val type: ProviderType = ProviderType.GEMINI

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
        ).getOrElse {
            return@withContext Result.failure(AiException(AiErrorClassifier.fromException(it)))
        }

        val request = Request.Builder()
            .url("$baseUrl/v1beta/models?pageSize=100")
            .header("x-goog-api-key", apiKey)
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
                val modelsArr = root["models"]?.jsonArray ?: JsonArray(emptyList())
                val models = modelsArr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val rawName = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        ?: emptyList()
                    if (methods.isNotEmpty() && !methods.contains("generateContent")) {
                        return@mapNotNull null
                    }
                    val id = rawName.removePrefix("models/")
                    val display = obj["displayName"]?.jsonPrimitive?.contentOrNull ?: id
                    ModelInfo(id = id, displayName = display, ownedBy = "Google")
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

        val cleanModel = request.modelId.removePrefix("models/")
        val url = "$baseUrl/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"
        val payload = buildRequestPayload(request).toString()

        val httpRequest = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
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
                val source = response.body?.source() ?: run {
                    emit(AiStreamEvent.Failed(AiError.InvalidResponse("Empty response stream")))
                    return@flow
                }

                val accumulator = GeminiStreamAccumulator(json)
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
                        if (streamEvent is AiStreamEvent.Failed) failed = streamEvent.error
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
        if (request.systemPrompt.isNotBlank()) {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", request.systemPrompt) })
                })
            })
        }
        put("contents", buildContentsJson(request.turns))
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        for (tool in request.tools) {
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parametersSchema)
                            })
                        }
                    })
                })
            })
        }
        put("generationConfig", buildJsonObject {
            put("maxOutputTokens", request.maxOutputTokens)
        })
    }

    private fun buildContentsJson(turns: List<AiConversationTurn>): JsonArray = buildJsonArray {
        for (turn in turns) {
            when (turn.role) {
                TurnRole.USER -> {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", turn.text) })
                        })
                    })
                }
                TurnRole.ASSISTANT -> {
                    val parts = if (
                        turn.rawProviderType == ProviderType.GEMINI &&
                        !turn.rawProviderPayloadJson.isNullOrBlank()
                    ) {
                        try {
                            json.parseToJsonElement(turn.rawProviderPayloadJson).jsonArray
                        } catch (_: Exception) {
                            fallbackParts(turn)
                        }
                    } else {
                        fallbackParts(turn)
                    }
                    if (parts.isNotEmpty()) {
                        add(buildJsonObject {
                            put("role", "model")
                            put("parts", parts)
                        })
                    }
                }
                TurnRole.TOOL -> {
                    val parts = buildJsonArray {
                        for (res in turn.toolResults) {
                            val responseJson: JsonElement = try {
                                val parsed = json.parseToJsonElement(res.content)
                                if (parsed is JsonObject) parsed
                                else buildJsonObject { put("result", parsed) }
                            } catch (_: Exception) {
                                buildJsonObject { put("result", res.content) }
                            }
                            add(buildJsonObject {
                                put("functionResponse", buildJsonObject {
                                    put("name", res.toolName)
                                    put("response", responseJson)
                                })
                            })
                        }
                    }
                    if (parts.isNotEmpty()) {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", parts)
                        })
                    }
                }
            }
        }
    }

    private fun fallbackParts(turn: AiConversationTurn): JsonArray = buildJsonArray {
        if (turn.text.isNotEmpty()) {
            add(buildJsonObject { put("text", turn.text) })
        }
        for (tc in turn.toolCalls) {
            val args = try {
                json.parseToJsonElement(tc.argumentsJson)
            } catch (_: Exception) {
                buildJsonObject { }
            }
            add(buildJsonObject {
                put("functionCall", buildJsonObject {
                    put("name", tc.name)
                    put("args", args)
                })
            })
        }
    }
}

/**
 * Stateful SSE parser for Gemini streamGenerateContent?alt=sse chunks.
 * Preserves raw parts including thought & thoughtSignature verbatim.
 */
internal class GeminiStreamAccumulator(
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    private val fullText = StringBuilder()
    private val toolCalls = mutableListOf<AiToolCall>()
    private val rawParts = mutableListOf<JsonObject>()
    private var finishReason: String? = null
    private var inputTokens = 0
    private var outputTokens = 0
    private var callSeq = 0

    fun consume(sse: SseEvent): List<AiStreamEvent> {
        val out = mutableListOf<AiStreamEvent>()
        val data = sse.data.trim()
        if (data.isEmpty() || data == "[DONE]") return out

        val root = try {
            json.parseToJsonElement(data).jsonObject
        } catch (_: Exception) {
            return out
        }

        root["error"]?.jsonObject?.let {
            val code = it["code"]?.jsonPrimitive?.intOrNull ?: 500
            out.add(AiStreamEvent.Failed(AiErrorClassifier.fromHttp(code, data)))
            return out
        }

        root["usageMetadata"]?.jsonObject?.let { meta ->
            inputTokens = meta["promptTokenCount"]?.jsonPrimitive?.intOrNull ?: inputTokens
            outputTokens = meta["candidatesTokenCount"]?.jsonPrimitive?.intOrNull ?: outputTokens
            out.add(AiStreamEvent.Usage(TokenUsage(inputTokens, outputTokens)))
        }

        val candidates = root["candidates"]?.jsonArray ?: return out
        if (candidates.isEmpty()) return out
        val candidate = candidates[0].jsonObject
        candidate["finishReason"]?.jsonPrimitive?.contentOrNull?.let { finishReason = it }
        val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return out

        for (elem in parts) {
            val part = elem as? JsonObject ?: continue
            rawParts.add(part)
            val isThought = part["thought"]?.jsonPrimitive?.booleanOrNull == true
            val text = part["text"]?.jsonPrimitive?.contentOrNull
            if (text != null && !isThought && text.isNotEmpty()) {
                fullText.append(text)
                out.add(AiStreamEvent.TextDelta(text))
            }
            part["functionCall"]?.jsonObject?.let { fc ->
                val name = fc["name"]?.jsonPrimitive?.contentOrNull ?: return@let
                val argsObj = fc["args"]?.toString() ?: "{}"
                val id = fc["id"]?.jsonPrimitive?.contentOrNull ?: "gemini_call_${++callSeq}"
                val tc = AiToolCall(id = id, name = name, argumentsJson = argsObj)
                toolCalls.add(tc)
                out.add(AiStreamEvent.ToolCallReady(tc))
            }
        }
        return out
    }

    fun buildCompleted(): AiStreamEvent.Completed {
        val partsJson = if (rawParts.isNotEmpty()) JsonArray(rawParts).toString() else null
        return AiStreamEvent.Completed(
            fullText = fullText.toString(),
            toolCalls = toolCalls.toList(),
            rawProviderPayloadJson = partsJson,
            stopReason = finishReason,
            usage = TokenUsage(inputTokens, outputTokens)
        )
    }
}
