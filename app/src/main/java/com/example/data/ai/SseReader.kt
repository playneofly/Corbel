package com.example.data.ai

import okio.BufferedSource

data class SseEvent(
    val event: String? = null,
    val data: String
)

/**
 * Pure-Kotlin Server-Sent Events parser with no secret logging.
 * Supports multi-line data fields, comments (':'), and optional event names.
 */
object SseReader {
    fun readEvents(
        source: BufferedSource,
        isActive: () -> Boolean = { true },
        onEvent: (SseEvent) -> Unit
    ) {
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        fun flush() {
            if (dataLines.isNotEmpty()) {
                val payload = dataLines.joinToString("\n")
                onEvent(SseEvent(event = currentEvent, data = payload))
            }
            currentEvent = null
            dataLines.clear()
        }

        while (isActive() && !source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> Unit // SSE keepalive comment
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> {
                    val value = line.removePrefix("data:")
                    dataLines.add(if (value.startsWith(" ")) value.drop(1) else value)
                }
                else -> Unit
            }
        }
        flush()
    }

    /** Convenience helper for unit tests parsing a raw SSE transcript string. */
    fun parseTranscript(raw: String): List<SseEvent> {
        val events = mutableListOf<SseEvent>()
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        fun flush() {
            if (dataLines.isNotEmpty()) {
                events.add(SseEvent(currentEvent, dataLines.joinToString("\n")))
            }
            currentEvent = null
            dataLines.clear()
        }

        for (line in raw.replace("\r\n", "\n").split('\n')) {
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> Unit
                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                line.startsWith("data:") -> {
                    val value = line.removePrefix("data:")
                    dataLines.add(if (value.startsWith(" ")) value.drop(1) else value)
                }
            }
        }
        flush()
        return events
    }
}
