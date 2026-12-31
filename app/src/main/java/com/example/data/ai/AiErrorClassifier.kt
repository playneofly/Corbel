package com.example.data.ai

import com.example.core.security.InsecureUrlException
import com.example.domain.ai.AiError
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object AiErrorClassifier {
    private val json = Json { ignoreUnknownKeys = true }

    fun fromHttp(
        code: Int,
        body: String,
        retryAfterHeader: String? = null
    ): AiError {
        val message = extractMessage(body).ifBlank { "HTTP $code" }
        val lower = message.lowercase()

        if (isRegionError(lower)) {
            return AiError.UnsupportedRegion(message)
        }
        if (isTokenLimitError(lower)) {
            return AiError.TokenLimit(message)
        }
        return when (code) {
            401 -> AiError.AuthError(message)
            403 -> {
                if (lower.contains("region") || lower.contains("location") || lower.contains("country")) {
                    AiError.UnsupportedRegion(message)
                } else {
                    AiError.AuthError(message)
                }
            }
            429 -> AiError.RateLimited(message, retryAfterHeader?.trim()?.toIntOrNull())
            503, 529 -> AiError.Overloaded(message)
            400, 413 -> {
                if (isTokenLimitError(lower)) AiError.TokenLimit(message)
                else AiError.InvalidResponse(message)
            }
            else -> {
                if (lower.contains("overloaded") || lower.contains("capacity")) {
                    AiError.Overloaded(message)
                } else {
                    AiError.Unknown(code, message)
                }
            }
        }
    }

    fun fromException(throwable: Throwable): AiError = when (throwable) {
        is CancellationException -> AiError.Cancelled()
        is InsecureUrlException -> AiError.InsecureUrl(throwable.message ?: "Insecure HTTP blocked")
        is UnknownHostException,
        is ConnectException,
        is SocketTimeoutException,
        is InterruptedIOException -> AiError.NoNetwork(throwable.message ?: "Network error")
        else -> {
            val msg = throwable.message ?: throwable::class.simpleName.orEmpty()
            if (msg.contains("cancel", ignoreCase = true) || msg.contains("closed", ignoreCase = true)) {
                AiError.Cancelled(msg)
            } else {
                AiError.Unknown(detail = msg)
            }
        }
    }

    private fun extractMessage(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val root = json.parseToJsonElement(trimmed).jsonObject
            val errObj = root["error"]?.jsonObject
            errObj?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
                ?: root["detail"]?.jsonPrimitive?.contentOrNull
                ?: trimmed.take(240)
        } catch (_: Exception) {
            trimmed.take(240)
        }
    }

    private fun isRegionError(lower: String): Boolean =
        lower.contains("user location is not supported") ||
            lower.contains("unsupported_country_region_territory") ||
            lower.contains("country, region, or territory not supported") ||
            lower.contains("not available in your region") ||
            lower.contains("not available in your country")

    private fun isTokenLimitError(lower: String): Boolean =
        lower.contains("context length") ||
            lower.contains("maximum context") ||
            lower.contains("prompt is too long") ||
            lower.contains("token limit") ||
            lower.contains("exceeds the maximum number of tokens") ||
            lower.contains("too many tokens")
}
