package com.example.data.repository

import com.example.core.diff.UnifiedDiff
import com.example.core.util.FormatUtils
import com.example.core.util.HashUtils
import com.example.data.ai.AiProviderRegistry
import com.example.data.db.ChatDao
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ChatSessionEntity
import com.example.data.db.GitFileSnapshotEntity
import com.example.data.db.GitSnapshotDao
import com.example.data.db.HistoryDao
import com.example.data.db.HistoryEntryEntity
import com.example.data.db.ProjectDao
import com.example.data.db.ProjectEntity
import com.example.data.db.ProviderConfigDao
import com.example.data.db.ProviderConfigEntity
import com.example.data.files.ProjectFileManager
import com.example.data.github.GitHubApiClient
import com.example.data.github.PushResult
import com.example.data.security.SecretStore
import com.example.domain.model.ChangeAction
import com.example.domain.model.ChangeSource
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRole
import com.example.domain.model.ChatSession
import com.example.domain.model.ConnectionInfo
import com.example.domain.model.GitHubBranch
import com.example.domain.model.GitHubRepo
import com.example.domain.model.GitHubUser
import com.example.domain.model.HistoryEntry
import com.example.domain.model.LocalGitChange
import com.example.domain.model.LocalGitChangeType
import com.example.domain.model.MessageStatus
import com.example.domain.model.ModelInfo
import com.example.domain.model.Project
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import com.example.domain.model.ToolCallRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class ProviderRepository(
    private val dao: ProviderConfigDao,
    private val secretStore: SecretStore,
    private val registry: AiProviderRegistry
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun ensureSeeded() {
        val existing = dao.getAll().map { it.id }.toSet()
        val now = System.currentTimeMillis()
        ProviderType.entries.forEachIndexed { idx, type ->
            val id = type.name.lowercase()
            if (id !in existing) {
                dao.upsert(
                    ProviderConfigEntity(
                        id = id,
                        type = type.name,
                        displayName = type.displayName,
                        baseUrl = type.defaultBaseUrl,
                        selectedModel = "", // Never hardcode model IDs
                        allowHttpLocal = false,
                        isDefault = existing.isEmpty() && idx == 0,
                        customModelsJson = "[]",
                        updatedAt = now
                    )
                )
            }
        }
    }

    fun observeProviders(): Flow<List<ProviderConfig>> =
        combine(
            dao.observeAll(),
            secretStore.observeAllKeyedProviderIds()
        ) { entities, keyedIds ->
            entities.map { entity -> entity.toDomain(hasKey = entity.id in keyedIds) }
        }

    suspend fun getProvider(id: String): ProviderConfig? {
        val entity = dao.getById(id) ?: return null
        val hasKey = !secretStore.getProviderApiKey(id).isNullOrBlank()
        return entity.toDomain(hasKey)
    }

    suspend fun getApiKey(id: String): String = secretStore.getProviderApiKey(id).orEmpty()

    suspend fun saveApiKey(id: String, key: String) {
        secretStore.saveProviderApiKey(id, key)
    }

    suspend fun clearApiKey(id: String) {
        secretStore.clearProviderApiKey(id)
    }

    suspend fun updateConfig(config: ProviderConfig) {
        dao.upsert(
            ProviderConfigEntity(
                id = config.id,
                type = config.type.name,
                displayName = config.displayName,
                baseUrl = config.baseUrl.trim(),
                selectedModel = config.selectedModel.trim(),
                allowHttpLocal = config.allowHttpLocal,
                isDefault = config.isDefault,
                customModelsJson = json.encodeToString(config.customModels.distinct()),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setDefaultProvider(id: String) {
        dao.clearDefault()
        dao.setDefault(id)
        secretStore.setDefaultProviderId(id)
    }

    suspend fun testConnection(config: ProviderConfig): Result<ConnectionInfo> {
        val apiKey = getApiKey(config.id)
        return registry.forType(config.type).testConnection(config, apiKey)
    }

    suspend fun fetchModels(config: ProviderConfig): Result<List<ModelInfo>> {
        val apiKey = getApiKey(config.id)
        return registry.forType(config.type).listModels(config, apiKey)
    }

    private fun ProviderConfigEntity.toDomain(hasKey: Boolean): ProviderConfig {
        val parsedType = ProviderType.entries.firstOrNull { it.name == type } ?: ProviderType.OPENAI_COMPATIBLE
        val models = try {
            json.decodeFromString<List<String>>(customModelsJson)
        } catch (_: Exception) {
            emptyList()
        }
        return ProviderConfig(
            id = id,
            type = parsedType,
            displayName = displayName,
            baseUrl = baseUrl,
            selectedModel = selectedModel,
            allowHttpLocal = allowHttpLocal,
            isDefault = isDefault,
            customModels = models,
            hasApiKey = hasKey,
            updatedAt = updatedAt
        )
    }
}

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val historyDao: HistoryDao,
    val fileManager: ProjectFileManager
) {
    fun observeProjects(): Flow<List<Project>> =
        combine(
            projectDao.observeAll(),
            historyDao.observeCountsByProject()
        ) { projects, counts ->
            val countMap = counts.associate { it.projectId to it.count }
            projects.map { entity ->
                val files = try {
                    fileManager.countFiles(entity.rootDirName)
                } catch (_: Exception) {
                    0
                }
                entity.toDomain(fileCount = files, changeCount = countMap[entity.id] ?: 0)
            }
        }

    fun observeProject(projectId: String): Flow<Project?> =
        projectDao.observeById(projectId).map { entity ->
            entity?.let {
                val files = try {
                    fileManager.countFiles(it.rootDirName)
                } catch (_: Exception) {
                    0
                }
                it.toDomain(fileCount = files, changeCount = historyDao.countByProject(it.id))
            }
        }

    suspend fun getProject(projectId: String): Project? {
        val entity = projectDao.getById(projectId) ?: return null
        val files = try {
            fileManager.countFiles(entity.rootDirName)
        } catch (_: Exception) {
            0
        }
        return entity.toDomain(fileCount = files, changeCount = historyDao.countByProject(entity.id))
    }

    suspend fun createProject(
        name: String,
        description: String,
        language: String,
        framework: String,
        createStarterFiles: Boolean = true
    ): Project = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val dirName = "${FormatUtils.sanitizeDirName(name)}-${id.take(6)}"
        val entity = ProjectEntity(
            id = id,
            name = name.trim(),
            description = description.trim(),
            language = language.trim(),
            framework = framework.trim(),
            rootDirName = dirName,
            createdAt = now,
            updatedAt = now
        )
        projectDao.upsert(entity)
        if (createStarterFiles) {
            fileManager.writeStarterFiles(dirName, entity.name, entity.language, entity.framework, entity.description)
        } else {
            fileManager.getProjectRoot(dirName)
        }
        entity.toDomain(fileCount = fileManager.countFiles(dirName), changeCount = 0)
    }

    suspend fun deleteProject(project: Project) = withContext(Dispatchers.IO) {
        projectDao.deleteById(project.id)
        try {
            fileManager.deleteProjectRoot(project.rootDirName)
        } catch (_: Exception) {
            // Directory already absent
        }
    }

    suspend fun touchProject(projectId: String) {
        projectDao.touch(projectId, System.currentTimeMillis())
    }

    fun observeHistory(projectId: String): Flow<List<HistoryEntry>> =
        historyDao.observeByProject(projectId).map { list -> list.map { it.toDomain() } }

    suspend fun recordHistory(entry: HistoryEntry) {
        historyDao.insert(
            HistoryEntryEntity(
                id = entry.id,
                projectId = entry.projectId,
                path = entry.path,
                action = entry.action.name,
                source = entry.source.name,
                summary = entry.summary,
                beforeContent = entry.beforeContent,
                afterContent = entry.afterContent,
                unifiedDiff = entry.unifiedDiff,
                additions = entry.additions,
                deletions = entry.deletions,
                timestamp = entry.timestamp
            )
        )
        projectDao.touch(entry.projectId, System.currentTimeMillis())
    }

    suspend fun revertHistoryEntry(project: Project, entry: HistoryEntry): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val current = fileManager.readFileOrNull(project.rootDirName, entry.path)
                val targetBefore = entry.beforeContent
                if (targetBefore == null) {
                    // Reverting a CREATE deletes the file
                    fileManager.delete(project.rootDirName, entry.path)
                } else {
                    fileManager.writeFile(project.rootDirName, entry.path, targetBefore)
                }
                val diff = UnifiedDiff.compute(entry.path, current, targetBefore)
                recordHistory(
                    HistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        path = entry.path,
                        action = ChangeAction.REVERT,
                        source = ChangeSource.USER,
                        summary = "Reverted ${entry.action.name.lowercase()} on ${entry.path}",
                        beforeContent = current,
                        afterContent = targetBefore,
                        unifiedDiff = diff.unifiedText,
                        additions = diff.additions,
                        deletions = diff.deletions
                    )
                )
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun ProjectEntity.toDomain(fileCount: Int, changeCount: Int) = Project(
        id = id,
        name = name,
        description = description,
        language = language,
        framework = framework,
        rootDirName = rootDirName,
        githubOwner = githubOwner,
        githubRepo = githubRepo,
        githubBranch = githubBranch,
        githubBaseSha = githubBaseSha,
        githubLastSyncAt = githubLastSyncAt,
        fileCount = fileCount,
        changeCount = changeCount,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun HistoryEntryEntity.toDomain() = HistoryEntry(
        id = id,
        projectId = projectId,
        path = path,
        action = ChangeAction.entries.firstOrNull { it.name == action } ?: ChangeAction.EDIT,
        source = ChangeSource.entries.firstOrNull { it.name == source } ?: ChangeSource.USER,
        summary = summary,
        beforeContent = beforeContent,
        afterContent = afterContent,
        unifiedDiff = unifiedDiff,
        additions = additions,
        deletions = deletions,
        timestamp = timestamp
    )
}

class ChatRepository(
    private val chatDao: ChatDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeSessions(projectId: String): Flow<List<ChatSession>> =
        chatDao.observeSessions(projectId).map { list ->
            list.map {
                ChatSession(
                    id = it.id,
                    projectId = it.projectId,
                    title = it.title,
                    providerConfigId = it.providerConfigId,
                    modelId = it.modelId,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt
                )
            }
        }

    suspend fun createSession(
        projectId: String,
        title: String = "Workspace session",
        providerConfigId: String? = null,
        modelId: String? = null
    ): ChatSession {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val entity = ChatSessionEntity(
            id = id,
            projectId = projectId,
            title = title,
            providerConfigId = providerConfigId,
            modelId = modelId,
            createdAt = now,
            updatedAt = now
        )
        chatDao.upsertSession(entity)
        return ChatSession(id, projectId, title, providerConfigId, modelId, now, now)
    }

    suspend fun updateSessionTitle(sessionId: String, title: String) {
        chatDao.updateSessionTitle(sessionId, title.take(60), System.currentTimeMillis())
    }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> =
        chatDao.observeMessages(sessionId).map { list -> list.map { it.toDomain() } }

    suspend fun getMessages(sessionId: String): List<ChatMessage> =
        chatDao.getMessages(sessionId).map { it.toDomain() }

    suspend fun saveMessage(message: ChatMessage) {
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = message.id,
                sessionId = message.sessionId,
                role = message.role.name,
                text = message.text,
                toolCallsJson = if (message.toolCalls.isEmpty()) null else json.encodeToString(message.toolCalls),
                providerRawBlocksJson = message.providerRawBlocksJson,
                providerType = message.providerType?.name,
                status = message.status.name,
                errorMessage = message.errorMessage,
                inputTokens = message.inputTokens,
                outputTokens = message.outputTokens,
                timestamp = message.timestamp
            )
        )
    }

    private fun ChatMessageEntity.toDomain(): ChatMessage {
        val parsedCalls = if (toolCallsJson.isNullOrBlank()) {
            emptyList()
        } else {
            try {
                json.decodeFromString<List<ToolCallRecord>>(toolCallsJson)
            } catch (_: Exception) {
                emptyList()
            }
        }
        return ChatMessage(
            id = id,
            sessionId = sessionId,
            role = ChatRole.entries.firstOrNull { it.name == role } ?: ChatRole.USER,
            text = text,
            toolCalls = parsedCalls,
            providerRawBlocksJson = providerRawBlocksJson,
            providerType = providerType?.let { name -> ProviderType.entries.firstOrNull { it.name == name } },
            status = MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.COMPLETE,
            errorMessage = errorMessage,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            timestamp = timestamp
        )
    }
}

class GitHubRepository(
    private val apiClient: GitHubApiClient,
    private val secretStore: SecretStore,
    private val projectDao: ProjectDao,
    private val gitSnapshotDao: GitSnapshotDao,
    private val projectRepository: ProjectRepository,
    private val fileManager: ProjectFileManager
) {
    fun observeHasToken(): Flow<Boolean> = secretStore.observeHasGitHubToken()

    suspend fun hasToken(): Boolean = !secretStore.getGitHubToken().isNullOrBlank()

    suspend fun saveToken(token: String) = secretStore.saveGitHubToken(token)

    suspend fun clearToken() = secretStore.clearGitHubToken()

    suspend fun verifyToken(): Result<GitHubUser> {
        val token = secretStore.getGitHubToken().orEmpty()
        return apiClient.getUser(token)
    }

    suspend fun listRepositories(): Result<List<GitHubRepo>> {
        val token = secretStore.getGitHubToken().orEmpty()
        return apiClient.listRepositories(token)
    }

    suspend fun listBranches(owner: String, repo: String): Result<List<GitHubBranch>> {
        val token = secretStore.getGitHubToken().orEmpty()
        return apiClient.listBranches(token, owner, repo)
    }

    suspend fun importIntoProject(
        project: Project,
        owner: String,
        repo: String,
        branch: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val token = secretStore.getGitHubToken().orEmpty()
        val snapshot = apiClient.fetchRepoFiles(token, owner, repo, branch)
            .getOrElse { return@withContext Result.failure(it) }

        val entities = mutableListOf<GitFileSnapshotEntity>()
        for (file in snapshot.files) {
            val before = fileManager.readFileOrNull(project.rootDirName, file.path)
            fileManager.writeFile(project.rootDirName, file.path, file.content)
            val hash = HashUtils.sha256Hex(file.content)
            entities.add(
                GitFileSnapshotEntity(
                    projectId = project.id,
                    path = file.path,
                    blobSha = file.sha,
                    contentHash = hash,
                    contentText = file.content
                )
            )
            if (before != file.content) {
                val diff = UnifiedDiff.compute(file.path, before, file.content)
                projectRepository.recordHistory(
                    HistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        path = file.path,
                        action = ChangeAction.GITHUB_PULL,
                        source = ChangeSource.GITHUB,
                        summary = "Imported from $owner/$repo ($branch)",
                        beforeContent = before,
                        afterContent = file.content,
                        unifiedDiff = diff.unifiedText,
                        additions = diff.additions,
                        deletions = diff.deletions
                    )
                )
            }
        }
        gitSnapshotDao.clearProject(project.id)
        if (entities.isNotEmpty()) gitSnapshotDao.insertAll(entities)
        projectDao.updateGitHubLink(
            id = project.id,
            owner = owner,
            repo = repo,
            branch = branch,
            baseSha = snapshot.commitSha,
            syncAt = System.currentTimeMillis()
        )
        Result.success(snapshot.files.size)
    }

    suspend fun detectLocalChanges(project: Project): List<LocalGitChange> = withContext(Dispatchers.IO) {
        val snapshots = gitSnapshotDao.getByProject(project.id).associateBy { it.path }
        val localPaths = fileManager.listAllFilePaths(project.rootDirName).toSet()
        val changes = mutableListOf<LocalGitChange>()

        for (path in localPaths.sorted()) {
            val content = fileManager.readFileOrNull(project.rootDirName, path) ?: continue
            val localHash = HashUtils.sha256Hex(content)
            val snap = snapshots[path]
            when {
                snap == null -> {
                    val diff = UnifiedDiff.compute(path, null, content)
                    changes.add(
                        LocalGitChange(
                            path = path,
                            type = LocalGitChangeType.ADDED,
                            beforeContent = null,
                            afterContent = content,
                            unifiedDiff = diff.unifiedText,
                            additions = diff.additions,
                            deletions = diff.deletions
                        )
                    )
                }
                snap.contentHash != localHash -> {
                    val diff = UnifiedDiff.compute(path, snap.contentText, content)
                    changes.add(
                        LocalGitChange(
                            path = path,
                            type = LocalGitChangeType.MODIFIED,
                            beforeContent = snap.contentText,
                            afterContent = content,
                            unifiedDiff = diff.unifiedText,
                            additions = diff.additions,
                            deletions = diff.deletions
                        )
                    )
                }
            }
        }

        for ((path, snap) in snapshots.entries.sortedBy { it.key }) {
            if (path !in localPaths) {
                val diff = UnifiedDiff.compute(path, snap.contentText, null)
                changes.add(
                    LocalGitChange(
                        path = path,
                        type = LocalGitChangeType.DELETED,
                        beforeContent = snap.contentText,
                        afterContent = null,
                        unifiedDiff = diff.unifiedText,
                        additions = 0,
                        deletions = diff.deletions
                    )
                )
            }
        }
        changes
    }

    suspend fun pull(project: Project): Result<Int> {
        val owner = project.githubOwner ?: return Result.failure(IllegalStateException("Not linked"))
        val repo = project.githubRepo ?: return Result.failure(IllegalStateException("Not linked"))
        val branch = project.githubBranch ?: "main"
        val token = secretStore.getGitHubToken().orEmpty()
        val remoteHead = apiClient.getBranchHeadSha(token, owner, repo, branch)
            .getOrElse { return Result.failure(it) }
        if (remoteHead == null) return Result.success(0)
        if (remoteHead == project.githubBaseSha) return Result.success(0)
        return importIntoProject(project, owner, repo, branch)
    }

    suspend fun commitAndPush(
        project: Project,
        commitMessage: String,
        changes: List<LocalGitChange>
    ): Result<PushResult> = withContext(Dispatchers.IO) {
        val owner = project.githubOwner ?: return@withContext Result.failure(IllegalStateException("Not linked"))
        val repo = project.githubRepo ?: return@withContext Result.failure(IllegalStateException("Not linked"))
        val branch = project.githubBranch ?: "main"
        val token = secretStore.getGitHubToken().orEmpty()

        val pushResult = apiClient.commitAndPush(
            token = token,
            owner = owner,
            repo = repo,
            branch = branch,
            expectedBaseSha = project.githubBaseSha,
            commitMessage = commitMessage.trim().ifEmpty { "Update from Corbel" },
            changes = changes
        ).getOrElse { return@withContext Result.failure(it) }

        // Refresh local snapshot hashes after confirmed push
        val localPaths = fileManager.listAllFilePaths(project.rootDirName)
        val newSnapshots = localPaths.mapNotNull { path ->
            val text = fileManager.readFileOrNull(project.rootDirName, path) ?: return@mapNotNull null
            GitFileSnapshotEntity(
                projectId = project.id,
                path = path,
                blobSha = HashUtils.gitBlobSha1(text.toByteArray(Charsets.UTF_8)),
                contentHash = HashUtils.sha256Hex(text),
                contentText = text
            )
        }
        gitSnapshotDao.clearProject(project.id)
        if (newSnapshots.isNotEmpty()) gitSnapshotDao.insertAll(newSnapshots)
        projectDao.updateGitHubLink(
            id = project.id,
            owner = owner,
            repo = repo,
            branch = branch,
            baseSha = pushResult.newCommitSha,
            syncAt = System.currentTimeMillis()
        )
        Result.success(pushResult)
    }
}
