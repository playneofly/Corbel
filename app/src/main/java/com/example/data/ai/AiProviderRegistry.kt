package com.example.data.ai

import com.example.domain.ai.AiProvider
import com.example.domain.model.ProviderType
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AiProviderRegistry(
    httpClient: OkHttpClient = defaultHttpClient()
) {
    private val adapters: Map<ProviderType, AiProvider> = mapOf(
        ProviderType.ANTHROPIC to AnthropicProviderAdapter(httpClient),
        ProviderType.OPENAI to OpenAiProviderAdapter(httpClient, ProviderType.OPENAI),
        ProviderType.GEMINI to GeminiProviderAdapter(httpClient),
        ProviderType.OPENAI_COMPATIBLE to OpenAiProviderAdapter(httpClient, ProviderType.OPENAI_COMPATIBLE)
    )

    fun forType(type: ProviderType): AiProvider =
        adapters[type] ?: error("Unsupported provider type: $type")

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // Explicitly NO HTTP logging interceptor to guarantee secrets are never logged.
            .build()
    }
}
