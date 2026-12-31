package com.example.domain.build

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

enum class BuildTaskType {
    ASSEMBLE_DEBUG,
    RUN_TESTS,
    LINT
}

sealed interface BuildEvent {
    data class Unavailable(val reason: String) : BuildEvent
    data class LogLine(val line: String, val isError: Boolean = false) : BuildEvent
    data class Completed(val success: Boolean, val artifactPath: String? = null) : BuildEvent
}

/**
 * Contract for compiling and verifying projects.
 * Intentionally has no on-device implementation yet — Corbel never fakes builds, logs, or APKs.
 */
interface BuildRunner {
    val isAvailable: Boolean
    val statusSummary: String
    fun runBuild(projectId: String, task: BuildTaskType): Flow<BuildEvent>
}

class UnimplementedBuildRunner : BuildRunner {
    override val isAvailable: Boolean = false
    override val statusSummary: String = "Not implemented yet"

    override fun runBuild(projectId: String, task: BuildTaskType): Flow<BuildEvent> =
        flowOf(
            BuildEvent.Unavailable(
                "On-device builds are not implemented yet. Push via GitHub Sync to build externally."
            )
        )
}
