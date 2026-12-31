package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE projects SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long)

    @Query(
        "UPDATE projects SET githubOwner = :owner, githubRepo = :repo, githubBranch = :branch, " +
            "githubBaseSha = :baseSha, githubLastSyncAt = :syncAt, updatedAt = :syncAt WHERE id = :id"
    )
    suspend fun updateGitHubLink(
        id: String,
        owner: String,
        repo: String,
        branch: String,
        baseSha: String?,
        syncAt: Long
    )
}

@Dao
interface ProviderConfigDao {
    @Query("SELECT * FROM provider_configs ORDER BY isDefault DESC, displayName ASC")
    fun observeAll(): Flow<List<ProviderConfigEntity>>

    @Query("SELECT * FROM provider_configs ORDER BY isDefault DESC, displayName ASC")
    suspend fun getAll(): List<ProviderConfigEntity>

    @Query("SELECT * FROM provider_configs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: ProviderConfigEntity)

    @Query("UPDATE provider_configs SET isDefault = 0")
    suspend fun clearDefault()

    @Query("UPDATE provider_configs SET isDefault = 1 WHERE id = :id")
    suspend fun setDefault(id: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions WHERE projectId = :projectId ORDER BY updatedAt DESC")
    fun observeSessions(projectId: String): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt, title = :title WHERE id = :sessionId")
    suspend fun updateSessionTitle(sessionId: String, title: String, updatedAt: Long)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessages(sessionId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries WHERE projectId = :projectId ORDER BY timestamp DESC")
    fun observeByProject(projectId: String): Flow<List<HistoryEntryEntity>>

    @Query("SELECT COUNT(*) FROM history_entries WHERE projectId = :projectId")
    suspend fun countByProject(projectId: String): Int

    @Query("SELECT projectId, COUNT(*) as count FROM history_entries GROUP BY projectId")
    fun observeCountsByProject(): Flow<List<ProjectCountRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntryEntity)
}

data class ProjectCountRow(
    val projectId: String,
    val count: Int
)

@Dao
interface GitSnapshotDao {
    @Query("SELECT * FROM git_file_snapshots WHERE projectId = :projectId")
    suspend fun getByProject(projectId: String): List<GitFileSnapshotEntity>

    @Query("DELETE FROM git_file_snapshots WHERE projectId = :projectId")
    suspend fun clearProject(projectId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<GitFileSnapshotEntity>)
}
