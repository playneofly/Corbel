package com.example

import com.example.data.ai.AnthropicStreamAccumulator
import com.example.data.ai.GeminiStreamAccumulator
import com.example.data.ai.OpenAiStreamAccumulator
import com.example.data.ai.SseReader
import com.example.domain.ai.AiError
import com.example.domain.ai.AiStreamEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun sseReaderParsesCommentsEventsAndMultilineData() {
        val raw = """
            : keep-alive

            event: content_block_delta
            data: {"line":1}

            data: first
            data: second

        """.trimIndent()
        val events = SseReader.parseTranscript(raw)
        assertEquals(2, events.size)
        assertEquals("content_block_delta", events[0].event)
        assertEquals("""{"line":1}""", events[0].data)
        assertEquals("first\nsecond", events[1].data)
    }

    @Test
    fun anthropicAccumulatorPreservesThinkingSignatureAndToolUse() {
        val acc = AnthropicStreamAccumulator(json)
        val transcript = """
            event: message_start
            data: {"type":"message_start","message":{"usage":{"input_tokens":120}}}

            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Checking files"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"sig_opaque_123"}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":0}

            event: content_block_start
            data: {"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Let me read it."}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":1}

            event: content_block_start
            data: {"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"toolu_1","name":"read_file","input":{}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"{\"path\":"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"\"README.md\"}"}}

            event: content_block_stop
            data: {"type":"content_block_stop","index":2}

            event: message_delta
            data: {"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":45}}
        """.trimIndent()

        val events = SseReader.parseTranscript(transcript).flatMap { acc.consume(it) }
        val completed = acc.buildCompleted()

        assertTrue(events.any { it is AiStreamEvent.TextDelta && it.delta == "Let me read it." })
        assertEquals("Let me read it.", completed.fullText)
        assertEquals(1, completed.toolCalls.size)
        assertEquals("toolu_1", completed.toolCalls[0].id)
        assertEquals("read_file", completed.toolCalls[0].name)
        assertEquals("""{"path":"README.md"}""", completed.toolCalls[0].argumentsJson)
        assertEquals(120, completed.usage?.inputTokens)
        assertEquals(45, completed.usage?.outputTokens)

        val rawBlocks = json.parseToJsonElement(completed.rawProviderPayloadJson!!).jsonArray
        assertEquals(3, rawBlocks.size)
        assertEquals("thinking", rawBlocks[0].jsonObject["type"]?.jsonPrimitive?.content)
        assertEquals("sig_opaque_123", rawBlocks[0].jsonObject["signature"]?.jsonPrimitive?.content)
    }

    @Test
    fun openAiAccumulatorAssemblesChunkedToolCallsAndReasoning() {
        val acc = OpenAiStreamAccumulator(json)
        val transcript = """
            data: {"choices":[{"delta":{"reasoning_content":"step 1","content":"Hi "}}]}

            data: {"choices":[{"delta":{"content":"there"}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_abc","type":"function","function":{"name":"list_","arguments":"{\"re"}}]}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"files","arguments":"cursive\":true}"}}]}}]}

            data: {"choices":[{"finish_reason":"tool_calls","delta":{}}],"usage":{"prompt_tokens":50,"completion_tokens":18}}

            data: [DONE]
        """.trimIndent()

        SseReader.parseTranscript(transcript).forEach { acc.consume(it) }
        val completed = acc.buildCompleted()

        assertEquals("Hi there", completed.fullText)
        assertEquals(1, completed.toolCalls.size)
        assertEquals("call_abc", completed.toolCalls[0].id)
        assertEquals("list_files", completed.toolCalls[0].name)
        assertEquals("""{"recursive":true}""", completed.toolCalls[0].argumentsJson)
        assertEquals(50, completed.usage?.inputTokens)
        assertEquals(18, completed.usage?.outputTokens)
        val rawMsg = json.parseToJsonElement(completed.rawProviderPayloadJson!!).jsonObject
        assertEquals("step 1", rawMsg["reasoning_content"]?.jsonPrimitive?.content)
    }

    @Test
    fun geminiAccumulatorPreservesThoughtSignatureAndFunctionCall() {
        val acc = GeminiStreamAccumulator(json)
        val transcript = """
            data: {"candidates":[{"content":{"parts":[{"text":"Thinking...","thought":true,"thoughtSignature":"opaque_sig_99"},{"text":"Done reading."}],"role":"model"}}]}

            data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"search","args":{"query":"Corbel"}}}],"role":"model"},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":80,"candidatesTokenCount":20}}
        """.trimIndent()

        SseReader.parseTranscript(transcript).forEach { acc.consume(it) }
        val completed = acc.buildCompleted()

        assertEquals("Done reading.", completed.fullText)
        assertEquals(1, completed.toolCalls.size)
        assertEquals("search", completed.toolCalls[0].name)
        assertEquals("""{"query":"Corbel"}""", completed.toolCalls[0].argumentsJson)
        assertNotNull(completed.rawProviderPayloadJson)
        val rawParts = json.parseToJsonElement(completed.rawProviderPayloadJson!!).jsonArray
        assertEquals("opaque_sig_99", rawParts[0].jsonObject["thoughtSignature"]?.jsonPrimitive?.content)
    }

    @Test
    fun anthropicAccumulatorEmitsOverloadedErrorEvent() {
        val acc = AnthropicStreamAccumulator(json)
        val events = SseReader.parseTranscript(
            """
            event: error
            data: {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}
            """.trimIndent()
        ).flatMap { acc.consume(it) }

        assertEquals(1, events.size)
        val failed = events[0] as AiStreamEvent.Failed
        assertTrue(failed.error is AiError.Overloaded)
    }
}
