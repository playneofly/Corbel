package com.example.domain.model

import com.example.core.diff.DiffLine
import kotlinx.serialization.Serializable

@Serializable
enum class ProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val supportsCustomBaseUrl: Boolean
) {
    ANTHROPIC(
        displayName = "Anthropic",
        defaultBaseUrl = "https://api.anthropic.com",
        supportsCustomBaseUrl = false
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        supportsCustomBaseUrl = false
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        supportsCustomBaseUrl = false
    ),
    OPENAI_COMPATIBLE(
        displayName = "OpenAI-compatible",
        defaultBaseUrl = "",
        supportsCustomBaseUrl = true
    )
}

data class ProviderConfig(
    val id: String,
    val type: ProviderType,
    val displayName: String,
    val baseUrl: String,
    val selectedModel: String = "",
    val allowHttpLocal: Boolean = false,
    val isDefault: Boolean = false,
    val customModels: List<String> = emptyList(),
    val hasApiKey: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ModelInfo(
    val id: String,
    val displayName: String = id,
    val ownedBy: String? = null
)

data class ConnectionInfo(
    val latencyMs: Long,
    val detail: String = ""
)

data class TokenUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0
)

data class Project(
    val id: String,
    val name: String,
    val description: String,
    val language: String,
    val framework: String,
    val rootDirName: String,
    val githubOwner: String? = null,
    val githubRepo: String? = null,
    val githubBranch: String? = null,
    val githubBaseSha: String? = null,
    val githubLastSyncAt: Long? = null,
    val fileCount: Int = 0,
    val changeCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isGitHubLinked: Boolean get() = !githubOwner.isNullOrBlank() && !githubRepo.isNullOrBlank()
    val fullRepoName: String? get() = if (isGitHubLinked) "$githubOwner/$githubRepo" else null
}

data class ProjectFileNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val depth: Int = 0
)

data class SearchMatch(
    val path: String,
    val lineNumber: Int,
    val lineContent: String
)

enum class ChatRole { USER, ASSISTANT, TOOL }

enum class MessageStatus { STREAMING, COMPLETE, ERROR, CANCELLED }

@Serializable
data class ToolCallRecord(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val status: String = "pending", // pending, running, done, rejected, error
    val resultSummary: String? = null
)

data class ChatSession(
    val id: String,
    val projectId: String,
    val title: String,
    val providerConfigId: String? = null,
    val modelId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: ChatRole,
    val text: String,
    val toolCalls: List<ToolCallRecord> = emptyList(),
    val providerRawBlocksJson: String? = null,
    val providerType: ProviderType? = null,
    val status: MessageStatus = MessageStatus.COMPLETE,
    val errorMessage: String? = null,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

enum class ChangeAction { CREATE, EDIT, DELETE, REVERT, GITHUB_PULL, MANUAL_SAVE }

enum class ChangeSource { AI, USER, GITHUB }

data class HistoryEntry(
    val id: String,
    val projectId: String,
    val path: String,
    val action: ChangeAction,
    val source: ChangeSource,
    val summary: String,
    val beforeContent: String?,
    val afterContent: String?,
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int,
    val timestamp: Long = System.currentTimeMillis()
)

enum class PendingChangeType { CREATE, EDIT, DELETE }

data class PendingFileChange(
    val toolCallId: String,
    val type: PendingChangeType,
    val path: String,
    val beforeContent: String?,
    val afterContent: String?,
    val diffLines: List<DiffLine>,
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int
)

enum class AppThemeMode { DARK, LIGHT, SYSTEM }

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    PERSIAN("fa", true)
}

data class GitHubUser(
    val login: String,
    val name: String?
)

data class GitHubRepo(
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String?,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val isEmpty: Boolean,
    val updatedAt: String?
)

data class GitHubBranch(
    val name: String,
    val commitSha: String
)

enum class LocalGitChangeType { ADDED, MODIFIED, DELETED }

data class LocalGitChange(
    val path: String,
    val type: LocalGitChangeType,
    val beforeContent: String?,
    val afterContent: String?,
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int
)
