package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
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
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "provider_configs")
data class ProviderConfigEntity(
    @PrimaryKey val id: String,
    val type: String,
    val displayName: String,
    val baseUrl: String,
    val selectedModel: String = "",
    val allowHttpLocal: Boolean = false,
    val isDefault: Boolean = false,
    val customModelsJson: String = "[]",
    val updatedAt: Long
)

@Entity(
    tableName = "chat_sessions",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val title: String,
    val providerConfigId: String? = null,
    val modelId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val text: String,
    val toolCallsJson: String? = null,
    val providerRawBlocksJson: String? = null,
    val providerType: String? = null,
    val status: String,
    val errorMessage: String? = null,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val timestamp: Long
)

@Entity(
    tableName = "history_entries",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class HistoryEntryEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val path: String,
    val action: String,
    val source: String,
    val summary: String,
    val beforeContent: String? = null,
    val afterContent: String? = null,
    val unifiedDiff: String,
    val additions: Int,
    val deletions: Int,
    val timestamp: Long
)

@Entity(
    tableName = "git_file_snapshots",
    primaryKeys = ["projectId", "path"],
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class GitFileSnapshotEntity(
    val projectId: String,
    val path: String,
    val blobSha: String,
    val contentHash: String,
    val contentText: String? = null
)
