package com.example.domain.ai

import com.example.domain.model.ConnectionInfo
import com.example.domain.model.ModelInfo
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import com.example.domain.model.TokenUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

/**
 * Single protocol-agnostic AI interface used by the rest of Corbel.
 * Each provider protocol lives in its own adapter inside data/ai/.
 */
interface AiProvider {
    val type: ProviderType

    suspend fun testConnection(
        config: ProviderConfig,
        apiKey: String
    ): Result<ConnectionInfo>

    suspend fun listModels(
        config: ProviderConfig,
        apiKey: String
    ): Result<List<ModelInfo>>

    fun streamChat(
        config: ProviderConfig,
        apiKey: String,
        request: AiChatRequest
    ): Flow<AiStreamEvent>
}

data class AiToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject
)

data class AiToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class AiToolResult(
    val toolCallId: String,
    val toolName: String,
    val content: String,
    val isError: Boolean = false
)

enum class TurnRole { USER, ASSISTANT, TOOL }

/**
 * Preserves provider-specific raw JSON blocks (e.g., Anthropic thinking/redacted_thinking,
 * OpenAI reasoning/tool_calls, Gemini thoughtSignature/functionCall parts) intact inside
 * each adapter so multi-turn tool loops never lose opaque provider state.
 */
data class AiConversationTurn(
    val role: TurnRole,
    val text: String = "",
    val toolCalls: List<AiToolCall> = emptyList(),
    val toolResults: List<AiToolResult> = emptyList(),
    val rawProviderPayloadJson: String? = null,
    val rawProviderType: ProviderType? = null
)

data class AiChatRequest(
    val modelId: String,
    val systemPrompt: String,
    val turns: List<AiConversationTurn>,
    val tools: List<AiToolDefinition> = emptyList(),
    val maxOutputTokens: Int = 4096
)

sealed interface AiStreamEvent {
    data class TextDelta(val delta: String) : AiStreamEvent
    data class ToolCallReady(val toolCall: AiToolCall) : AiStreamEvent
    data class Usage(val usage: TokenUsage) : AiStreamEvent
    data class Completed(
        val fullText: String,
        val toolCalls: List<AiToolCall>,
        val rawProviderPayloadJson: String?,
        val stopReason: String? = null,
        val usage: TokenUsage? = null
    ) : AiStreamEvent
    data class Failed(val error: AiError) : AiStreamEvent
}

sealed class AiError(val technicalDetail: String) {
    class AuthError(detail: String) : AiError(detail)
    class RateLimited(detail: String, val retryAfterSeconds: Int? = null) : AiError(detail)
    class Overloaded(detail: String) : AiError(detail)
    class UnsupportedRegion(detail: String) : AiError(detail)
    class TokenLimit(detail: String) : AiError(detail)
    class Cancelled(detail: String = "Cancelled") : AiError(detail)
    class NoNetwork(detail: String) : AiError(detail)
    class InsecureUrl(detail: String) : AiError(detail)
    class InvalidResponse(detail: String) : AiError(detail)
    class Unknown(val httpCode: Int? = null, detail: String) : AiError(detail)
}

class AiException(val aiError: AiError) : Exception(aiError.technicalDetail)
