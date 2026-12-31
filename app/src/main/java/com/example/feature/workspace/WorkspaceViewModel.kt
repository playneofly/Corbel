package com.example.feature.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.diff.UnifiedDiff
import com.example.data.files.BinaryFileException
import com.example.data.files.PathTraversalException
import com.example.domain.ai.AiConversationTurn
import com.example.domain.ai.AiError
import com.example.domain.ai.AiToolCall
import com.example.domain.ai.CorbelToolDefinitions
import com.example.domain.ai.ToolLoopEvent
import com.example.domain.ai.TurnRole
import com.example.domain.model.ChangeAction
import com.example.domain.model.ChangeSource
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRole
import com.example.domain.model.ChatSession
import com.example.domain.model.HistoryEntry
import com.example.domain.model.MessageStatus
import com.example.domain.model.PendingFileChange
import com.example.domain.model.Project
import com.example.domain.model.ProjectFileNode
import com.example.domain.model.ProviderConfig
import com.example.domain.model.SearchMatch
import com.example.domain.model.ToolCallRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class WorkspacePane { CHAT, FILES, EDITOR }

data class WorkspaceUiState(
    val project: Project? = null,
    val activePane: WorkspacePane = WorkspacePane.CHAT,
    val providers: List<ProviderConfig> = emptyList(),
    val selectedProviderId: String? = null,
    val selectedModelId: String = "",
    val session: ChatSession? = null,
    val messages: List<ChatMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val pendingChange: PendingFileChange? = null,
    val iterationLimitHit: Boolean = false,
    val chatError: AiError? = null,
    val chatErrorText: String? = null,
    // File explorer
    val currentDir: String = "",
    val files: List<ProjectFileNode> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<SearchMatch> = emptyList(),
    val fileError: String? = null,
    // Code editor
    val openFilePath: String? = null,
    val editorText: String = "",
    val savedText: String = "",
    val isBinaryFile: Boolean = false,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val editorStatus: String? = null
) {
    val isEditorDirty: Boolean get() = openFilePath != null && editorText != savedText
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val activeProvider: ProviderConfig?
        get() = providers.firstOrNull { it.id == selectedProviderId }
            ?: providers.firstOrNull { it.isDefault }
            ?: providers.firstOrNull { it.hasApiKey }
}

class WorkspaceViewModel(
    private val projectId: String,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var messagesJob: Job? = null

    init {
        viewModelScope.launch {
            container.projectRepository.observeProject(projectId).collect { project ->
                _uiState.update { it.copy(project = project) }
                if (project != null && _uiState.value.files.isEmpty()) {
                    refreshFiles()
                }
            }
        }
        viewModelScope.launch {
            container.providerRepository.observeProviders().collect { list ->
                _uiState.update { state ->
                    val chosen = state.selectedProviderId?.let { id -> list.firstOrNull { it.id == id } }
                        ?: list.firstOrNull { it.isDefault && it.hasApiKey }
                        ?: list.firstOrNull { it.hasApiKey }
                        ?: list.firstOrNull { it.isDefault }
                        ?: list.firstOrNull()
                    state.copy(
                        providers = list,
                        selectedProviderId = chosen?.id,
                        selectedModelId = state.selectedModelId.ifBlank { chosen?.selectedModel.orEmpty() }
                    )
                }
            }
        }
        viewModelScope.launch {
            val sessions = container.chatRepository.observeSessions(projectId).first()
            val session = sessions.firstOrNull() ?: container.chatRepository.createSession(projectId)
            attachSession(session)
        }
    }

    private fun attachSession(session: ChatSession) {
        _uiState.update { it.copy(session = session) }
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            container.chatRepository.observeMessages(session.id).collect { list ->
                _uiState.update { it.copy(messages = list) }
            }
        }
    }

    fun selectPane(pane: WorkspacePane) {
        _uiState.update { it.copy(activePane = pane) }
        if (pane == WorkspacePane.FILES) refreshFiles()
    }

    fun selectProvider(providerId: String) {
        val provider = _uiState.value.providers.firstOrNull { it.id == providerId } ?: return
        _uiState.update {
            it.copy(
                selectedProviderId = provider.id,
                selectedModelId = provider.selectedModel
            )
        }
    }

    fun setModelId(modelId: String) {
        _uiState.update { it.copy(selectedModelId = modelId.trim()) }
    }

    fun startNewSession() {
        cancelStreaming()
        viewModelScope.launch {
            val state = _uiState.value
            val session = container.chatRepository.createSession(
                projectId = projectId,
                title = "Session",
                providerConfigId = state.activeProvider?.id,
                modelId = state.selectedModelId.ifBlank { null }
            )
            _uiState.update { it.copy(iterationLimitHit = false, chatError = null, chatErrorText = null) }
            attachSession(session)
        }
    }

    fun sendMessage(userText: String) {
        val prompt = userText.trim()
        if (prompt.isEmpty() || _uiState.value.isStreaming) return
        val state = _uiState.value
        val project = state.project ?: return
        val session = state.session ?: return
        val providerConfig = state.activeProvider ?: run {
            _uiState.update { it.copy(chatError = AiError.AuthError("No AI provider configured")) }
            return
        }
        val modelId = state.selectedModelId.ifBlank { providerConfig.selectedModel }.trim()
        if (modelId.isEmpty()) {
            _uiState.update { it.copy(chatErrorText = "Select or enter a model ID first.") }
            return
        }

        val isFirstUserMsg = state.messages.none { it.role == ChatRole.USER }

        streamJob = viewModelScope.launch {
            val apiKey = container.providerRepository.getApiKey(providerConfig.id)
            if (providerConfig.type != com.example.domain.model.ProviderType.OPENAI_COMPATIBLE && apiKey.isBlank()) {
                _uiState.update { it.copy(chatError = AiError.AuthError("Missing API key")) }
                return@launch
            }

            if (isFirstUserMsg) {
                container.chatRepository.updateSessionTitle(session.id, prompt.take(48))
            }

            val userMessage = ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = session.id,
                role = ChatRole.USER,
                text = prompt,
                status = MessageStatus.COMPLETE
            )
            container.chatRepository.saveMessage(userMessage)
            _uiState.update {
                it.copy(
                    isStreaming = true,
                    chatError = null,
                    chatErrorText = null,
                    iterationLimitHit = false
                )
            }

            // Build history turns keeping provider raw opaque blocks intact
            val existingTurns = container.chatRepository.getMessages(session.id)
                .filter { it.status == MessageStatus.COMPLETE || it.role == ChatRole.USER }
                .mapNotNull { msg ->
                    when (msg.role) {
                        ChatRole.USER -> AiConversationTurn(role = TurnRole.USER, text = msg.text)
                        ChatRole.ASSISTANT -> AiConversationTurn(
                            role = TurnRole.ASSISTANT,
                            text = msg.text,
                            toolCalls = msg.toolCalls.map {
                                AiToolCall(it.id, it.name, it.argumentsJson)
                            },
                            rawProviderPayloadJson = msg.providerRawBlocksJson,
                            rawProviderType = msg.providerType
                        )
                        ChatRole.TOOL -> null
                    }
                }

            val provider = container.aiProviderRegistry.forType(providerConfig.type)
            val systemPrompt = CorbelToolDefinitions.buildSystemPrompt(
                projectName = project.name,
                language = project.language,
                framework = project.framework,
                description = project.description
            )

            val streamingBuffers = mutableMapOf<String, StringBuilder>()
            val toolCallRecords = mutableMapOf<String, MutableList<ToolCallRecord>>()

            container.toolLoopUseCase.run(
                provider = provider,
                config = providerConfig,
                apiKey = apiKey,
                projectId = project.id,
                projectRootDir = project.rootDirName,
                modelId = modelId,
                systemPrompt = systemPrompt,
                initialTurns = existingTurns,
                onEvent = { ev ->
                    when (ev) {
                        is ToolLoopEvent.AssistantMessageStarted -> {
                            streamingBuffers[ev.messageId] = StringBuilder()
                            toolCallRecords[ev.messageId] = mutableListOf()
                            container.chatRepository.saveMessage(
                                ChatMessage(
                                    id = ev.messageId,
                                    sessionId = session.id,
                                    role = ChatRole.ASSISTANT,
                                    text = "",
                                    providerType = provider.type,
                                    status = MessageStatus.STREAMING
                                )
                            )
                        }
                        is ToolLoopEvent.AssistantTextDelta -> {
                            val buf = streamingBuffers.getOrPut(ev.messageId) { StringBuilder() }
                            buf.append(ev.delta)
                            updateMessageInDb(
                                messageId = ev.messageId,
                                sessionId = session.id,
                                text = buf.toString(),
                                tools = toolCallRecords[ev.messageId].orEmpty(),
                                providerType = provider.type,
                                status = MessageStatus.STREAMING
                            )
                        }
                        is ToolLoopEvent.AssistantToolCallDetected -> {
                            val list = toolCallRecords.getOrPut(ev.messageId) { mutableListOf() }
                            if (list.none { it.id == ev.toolCall.id }) {
                                list.add(
                                    ToolCallRecord(
                                        id = ev.toolCall.id,
                                        name = ev.toolCall.name,
                                        argumentsJson = ev.toolCall.argumentsJson,
                                        status = "pending"
                                    )
                                )
                            }
                            updateMessageInDb(
                                messageId = ev.messageId,
                                sessionId = session.id,
                                text = streamingBuffers[ev.messageId]?.toString().orEmpty(),
                                tools = list,
                                providerType = provider.type,
                                status = MessageStatus.STREAMING
                            )
                        }
                        is ToolLoopEvent.ToolStatusChanged -> {
                            val list = toolCallRecords[ev.messageId] ?: return@run
                            val idx = list.indexOfFirst { it.id == ev.toolCallId }
                            if (idx >= 0) {
                                list[idx] = list[idx].copy(
                                    status = ev.status,
                                    resultSummary = ev.summary
                                )
                                container.chatRepository.saveMessage(
                                    container.chatRepository.getMessages(session.id)
                                        .firstOrNull { it.id == ev.messageId }
                                        ?.copy(toolCalls = list.toList())
                                        ?: return@run
                                )
                                if (ev.status == "done") {
                                    refreshFiles()
                                    val openPath = _uiState.value.openFilePath
                                    if (openPath != null && !_uiState.value.isEditorDirty) {
                                        reloadOpenFileIfClean(openPath)
                                    }
                                }
                            }
                        }
                        is ToolLoopEvent.AssistantMessageCompleted -> {
                            container.chatRepository.saveMessage(
                                ChatMessage(
                                    id = ev.messageId,
                                    sessionId = session.id,
                                    role = ChatRole.ASSISTANT,
                                    text = ev.fullText,
                                    toolCalls = toolCallRecords[ev.messageId]?.toList().orEmpty(),
                                    providerRawBlocksJson = ev.rawProviderPayloadJson,
                                    providerType = provider.type,
                                    status = MessageStatus.COMPLETE,
                                    inputTokens = ev.usage?.inputTokens ?: 0,
                                    outputTokens = ev.usage?.outputTokens ?: 0
                                )
                            )
                        }
                        is ToolLoopEvent.ToolTurnCompleted -> Unit
                        is ToolLoopEvent.IterationLimitReached -> {
                            _uiState.update { it.copy(iterationLimitHit = true) }
                        }
                        is ToolLoopEvent.Failed -> {
                            val status = if (ev.error is AiError.Cancelled) MessageStatus.CANCELLED else MessageStatus.ERROR
                            if (ev.messageId != null) {
                                val existing = container.chatRepository.getMessages(session.id)
                                    .firstOrNull { it.id == ev.messageId }
                                container.chatRepository.saveMessage(
                                    (existing ?: ChatMessage(
                                        id = ev.messageId,
                                        sessionId = session.id,
                                        role = ChatRole.ASSISTANT,
                                        text = "",
                                        providerType = provider.type
                                    )).copy(
                                        status = status,
                                        errorMessage = ev.error.technicalDetail
                                    )
                                )
                            }
                            if (ev.error !is AiError.Cancelled) {
                                _uiState.update { it.copy(chatError = ev.error) }
                            }
                        }
                    }
                },
                awaitApproval = { pending ->
                    val deferred = CompletableDeferred<Boolean>()
                    approvalDeferred = deferred
                    _uiState.update { it.copy(pendingChange = pending) }
                    try {
                        deferred.await()
                    } finally {
                        _uiState.update { it.copy(pendingChange = null) }
                        approvalDeferred = null
                    }
                }
            )

            _uiState.update { it.copy(isStreaming = false, pendingChange = null) }
        }
    }

    fun resolvePendingChange(approved: Boolean) {
        approvalDeferred?.complete(approved)
    }

    fun cancelStreaming() {
        approvalDeferred?.complete(false)
        streamJob?.cancel()
        streamJob = null
        _uiState.update { it.copy(isStreaming = false, pendingChange = null) }
    }

    private suspend fun updateMessageInDb(
        messageId: String,
        sessionId: String,
        text: String,
        tools: List<ToolCallRecord>,
        providerType: com.example.domain.model.ProviderType,
        status: MessageStatus
    ) {
        container.chatRepository.saveMessage(
            ChatMessage(
                id = messageId,
                sessionId = sessionId,
                role = ChatRole.ASSISTANT,
                text = text,
                toolCalls = tools.toList(),
                providerType = providerType,
                status = status
            )
        )
    }

    // --- File Explorer Operations ---

    fun refreshFiles() {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val nodes = withContext(Dispatchers.IO) {
                try {
                    container.fileManager.listFiles(project.rootDirName, _uiState.value.currentDir, recursive = false)
                } catch (_: Exception) {
                    emptyList()
                }
            }
            _uiState.update { it.copy(files = nodes) }
        }
    }

    fun navigateDirectory(relativePath: String) {
        _uiState.update { it.copy(currentDir = relativePath, fileError = null) }
        refreshFiles()
    }

    fun navigateUp() {
        val cur = _uiState.value.currentDir
        if (cur.isEmpty()) return
        val parent = cur.substringBeforeLast('/', "")
        navigateDirectory(parent)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val project = _uiState.value.project ?: return
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        viewModelScope.launch {
            val hits = withContext(Dispatchers.IO) {
                container.fileManager.search(project.rootDirName, query)
            }
            _uiState.update { it.copy(searchResults = hits) }
        }
    }

    fun createFile(relativePath: String) {
        val project = _uiState.value.project ?: return
        val fullPath = joinPath(_uiState.value.currentDir, relativePath)
        viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    container.fileManager.writeFile(project.rootDirName, fullPath, "")
                }
                val diff = UnifiedDiff.compute(saved, null, "")
                container.projectRepository.recordHistory(
                    HistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        path = saved,
                        action = ChangeAction.CREATE,
                        source = ChangeSource.USER,
                        summary = "Created $saved",
                        beforeContent = null,
                        afterContent = "",
                        unifiedDiff = diff.unifiedText,
                        additions = 0,
                        deletions = 0
                    )
                )
                _uiState.update { it.copy(fileError = null) }
                refreshFiles()
                openFile(saved)
            } catch (e: PathTraversalException) {
                _uiState.update { it.copy(fileError = e.message) }
            } catch (e: Exception) {
                _uiState.update { it.copy(fileError = e.message) }
            }
        }
    }

    fun createFolder(relativePath: String) {
        val project = _uiState.value.project ?: return
        val fullPath = joinPath(_uiState.value.currentDir, relativePath)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    container.fileManager.createDirectory(project.rootDirName, fullPath)
                }
                _uiState.update { it.copy(fileError = null) }
                refreshFiles()
            } catch (e: Exception) {
                _uiState.update { it.copy(fileError = e.message) }
            }
        }
    }

    fun renameEntry(oldPath: String, newName: String) {
        val project = _uiState.value.project ?: return
        val parent = oldPath.substringBeforeLast('/', "")
        val newPath = joinPath(parent, newName)
        viewModelScope.launch {
            try {
                val renamed = withContext(Dispatchers.IO) {
                    container.fileManager.rename(project.rootDirName, oldPath, newPath)
                }
                if (_uiState.value.openFilePath == oldPath) {
                    _uiState.update { it.copy(openFilePath = renamed) }
                }
                _uiState.update { it.copy(fileError = null) }
                refreshFiles()
            } catch (e: Exception) {
                _uiState.update { it.copy(fileError = e.message) }
            }
        }
    }

    fun deleteEntry(path: String) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            try {
                val before = withContext(Dispatchers.IO) {
                    container.fileManager.readFileOrNull(project.rootDirName, path)
                }
                withContext(Dispatchers.IO) {
                    container.fileManager.delete(project.rootDirName, path)
                }
                val diff = UnifiedDiff.compute(path, before ?: "", null)
                container.projectRepository.recordHistory(
                    HistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        path = path,
                        action = ChangeAction.DELETE,
                        source = ChangeSource.USER,
                        summary = "Deleted $path",
                        beforeContent = before,
                        afterContent = null,
                        unifiedDiff = diff.unifiedText,
                        additions = 0,
                        deletions = diff.deletions
                    )
                )
                if (_uiState.value.openFilePath == path) {
                    _uiState.update {
                        it.copy(openFilePath = null, editorText = "", savedText = "", undoStack = emptyList(), redoStack = emptyList())
                    }
                }
                _uiState.update { it.copy(fileError = null) }
                refreshFiles()
            } catch (e: Exception) {
                _uiState.update { it.copy(fileError = e.message) }
            }
        }
    }

    // --- Code Editor Operations ---

    fun openFile(path: String) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            try {
                val content = withContext(Dispatchers.IO) {
                    container.fileManager.readFile(project.rootDirName, path)
                }
                _uiState.update {
                    it.copy(
                        openFilePath = path,
                        editorText = content,
                        savedText = content,
                        isBinaryFile = false,
                        undoStack = emptyList(),
                        redoStack = emptyList(),
                        editorStatus = null,
                        activePane = WorkspacePane.EDITOR
                    )
                }
            } catch (_: BinaryFileException) {
                _uiState.update {
                    it.copy(
                        openFilePath = path,
                        editorText = "",
                        savedText = "",
                        isBinaryFile = true,
                        activePane = WorkspacePane.EDITOR
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(fileError = e.message) }
            }
        }
    }

    private fun reloadOpenFileIfClean(path: String) {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                container.fileManager.readFileOrNull(project.rootDirName, path)
            }
            if (content != null) {
                _uiState.update { it.copy(editorText = content, savedText = content) }
            }
        }
    }

    fun onEditorTextChanged(newText: String) {
        val prev = _uiState.value.editorText
        if (newText == prev) return
        _uiState.update { state ->
            val nextUndo = (state.undoStack + prev).takeLast(MAX_UNDO_DEPTH)
            state.copy(
                editorText = newText,
                undoStack = nextUndo,
                redoStack = emptyList(),
                editorStatus = null
            )
        }
    }

    fun undo() {
        _uiState.update { state ->
            if (state.undoStack.isEmpty()) return@update state
            val restored = state.undoStack.last()
            state.copy(
                editorText = restored,
                undoStack = state.undoStack.dropLast(1),
                redoStack = (state.redoStack + state.editorText).takeLast(MAX_UNDO_DEPTH)
            )
        }
    }

    fun redo() {
        _uiState.update { state ->
            if (state.redoStack.isEmpty()) return@update state
            val reapplied = state.redoStack.last()
            state.copy(
                editorText = reapplied,
                redoStack = state.redoStack.dropLast(1),
                undoStack = (state.undoStack + state.editorText).takeLast(MAX_UNDO_DEPTH)
            )
        }
    }

    fun saveOpenFile(savedFeedbackText: String) {
        val state = _uiState.value
        val project = state.project ?: return
        val path = state.openFilePath ?: return
        val before = state.savedText
        val after = state.editorText
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.fileManager.writeFile(project.rootDirName, path, after)
            }
            if (before != after) {
                val diff = UnifiedDiff.compute(path, before, after)
                container.projectRepository.recordHistory(
                    HistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectId = project.id,
                        path = path,
                        action = ChangeAction.MANUAL_SAVE,
                        source = ChangeSource.USER,
                        summary = "Saved $path",
                        beforeContent = before,
                        afterContent = after,
                        unifiedDiff = diff.unifiedText,
                        additions = diff.additions,
                        deletions = diff.deletions
                    )
                )
            }
            _uiState.update { it.copy(savedText = after, editorStatus = savedFeedbackText) }
            refreshFiles()
        }
    }

    private fun joinPath(dir: String, name: String): String {
        val cleanName = name.trim().trimStart('/')
        return if (dir.isBlank()) cleanName else "$dir/$cleanName"
    }

    companion object {
        private const val MAX_UNDO_DEPTH = 60

        fun factory(projectId: String, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WorkspaceViewModel(projectId, container) as T
                }
            }
    }
}
