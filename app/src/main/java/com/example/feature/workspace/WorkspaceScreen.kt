package com.example.feature.workspace

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.CorbelLogoMark
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.components.UnifiedDiffView
import com.example.core.ui.components.localizeAiError
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.PendingChangeType
import com.example.domain.model.PendingFileChange
import com.example.domain.model.ToolCallRecord

@Composable
fun WorkspaceScreen(
    viewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBuildConsole: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenGitHubSync: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = CorbelThemeTokens.colors
    var menuExpanded by remember { mutableStateOf(false) }
    var sidePane by remember { mutableStateOf(WorkspacePane.FILES) }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Workspace header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("workspace_back_button")) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            CorbelLogoMark(size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.project?.name ?: stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                state.project?.let { p ->
                    Text(
                        text = if (p.isGitHubLinked) "${p.fullRepoName} (${p.githubBranch ?: "main"})" else p.language,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = { viewModel.startNewSession() },
                modifier = Modifier.testTag("workspace_new_session_button")
            ) {
                Icon(Icons.Outlined.AddComment, contentDescription = stringResource(R.string.workspace_new_session), tint = colors.muted)
            }
            IconButton(onClick = onOpenHistory, modifier = Modifier.testTag("workspace_history_button")) {
                Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.workspace_menu_history), tint = colors.muted)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("workspace_menu_button")) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = null, tint = colors.muted)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workspace_menu_github)) },
                        leadingIcon = { Icon(Icons.Outlined.CloudSync, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenGitHubSync()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workspace_menu_build)) },
                        leadingIcon = { Icon(Icons.Outlined.Build, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenBuildConsole()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workspace_menu_preview)) },
                        leadingIcon = { Icon(Icons.Outlined.Smartphone, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenPreview()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.nav_providers)) },
                        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenProviders()
                        }
                    )
                }
            }
        }
        HorizontalDivider(color = colors.border)

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val isSplitLayout = maxWidth >= 720.dp

            if (isSplitLayout) {
                // Tablet / foldable side-by-side layout: Files/Editor beside streaming Chat
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight()
                    ) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            val opts = listOf(
                                WorkspacePane.FILES to stringResource(R.string.workspace_tab_files),
                                WorkspacePane.EDITOR to stringResource(R.string.workspace_tab_editor)
                            )
                            opts.forEachIndexed { idx, (pane, label) ->
                                SegmentedButton(
                                    selected = (sidePane == pane) || (state.activePane == WorkspacePane.EDITOR && pane == WorkspacePane.EDITOR),
                                    onClick = {
                                        sidePane = pane
                                        viewModel.selectPane(pane)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, opts.size),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = colors.accentSubtle,
                                        activeContentColor = colors.accent
                                    )
                                ) {
                                    Text(label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        if (state.activePane == WorkspacePane.EDITOR || sidePane == WorkspacePane.EDITOR) {
                            CodeEditorPanel(
                                state = state,
                                onTextChanged = viewModel::onEditorTextChanged,
                                onUndo = viewModel::undo,
                                onRedo = viewModel::redo,
                                onSave = viewModel::saveOpenFile
                            )
                        } else {
                            FileExplorerPanel(
                                state = state,
                                onNavigateDir = viewModel::navigateDirectory,
                                onNavigateUp = viewModel::navigateUp,
                                onOpenFile = { path ->
                                    sidePane = WorkspacePane.EDITOR
                                    viewModel.openFile(path)
                                },
                                onSearchChanged = viewModel::updateSearchQuery,
                                onCreateFile = viewModel::createFile,
                                onCreateFolder = viewModel::createFolder,
                                onRename = viewModel::renameEntry,
                                onDelete = viewModel::deleteEntry
                            )
                        }
                    }

                    VerticalDivider(color = colors.border)

                    Box(
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                    ) {
                        ChatPanel(
                            state = state,
                            onSelectProvider = viewModel::selectProvider,
                            onSetModel = viewModel::setModelId,
                            onSend = viewModel::sendMessage,
                            onCancel = viewModel::cancelStreaming,
                            onResolvePending = viewModel::resolvePendingChange,
                            onOpenProviders = onOpenProviders
                        )
                    }
                }
            } else {
                // Compact phone layout: quick switcher between Chat, Files, Editor
                Column(modifier = Modifier.fillMaxSize()) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val tabs = listOf(
                            WorkspacePane.CHAT to stringResource(R.string.workspace_tab_chat),
                            WorkspacePane.FILES to stringResource(R.string.workspace_tab_files),
                            WorkspacePane.EDITOR to stringResource(R.string.workspace_tab_editor)
                        )
                        tabs.forEachIndexed { idx, (pane, label) ->
                            SegmentedButton(
                                selected = state.activePane == pane,
                                onClick = { viewModel.selectPane(pane) },
                                shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                                modifier = Modifier.testTag("workspace_tab_${pane.name.lowercase()}"),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = colors.accentSubtle,
                                    activeContentColor = colors.accent
                                )
                            ) {
                                Text(
                                    text = if (pane == WorkspacePane.EDITOR && state.isEditorDirty) "$label *" else label,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (state.activePane) {
                            WorkspacePane.CHAT -> ChatPanel(
                                state = state,
                                onSelectProvider = viewModel::selectProvider,
                                onSetModel = viewModel::setModelId,
                                onSend = viewModel::sendMessage,
                                onCancel = viewModel::cancelStreaming,
                                onResolvePending = viewModel::resolvePendingChange,
                                onOpenProviders = onOpenProviders
                            )
                            WorkspacePane.FILES -> FileExplorerPanel(
                                state = state,
                                onNavigateDir = viewModel::navigateDirectory,
                                onNavigateUp = viewModel::navigateUp,
                                onOpenFile = viewModel::openFile,
                                onSearchChanged = viewModel::updateSearchQuery,
                                onCreateFile = viewModel::createFile,
                                onCreateFolder = viewModel::createFolder,
                                onRename = viewModel::renameEntry,
                                onDelete = viewModel::deleteEntry
                            )
                            WorkspacePane.EDITOR -> CodeEditorPanel(
                                state = state,
                                onTextChanged = viewModel::onEditorTextChanged,
                                onUndo = viewModel::undo,
                                onRedo = viewModel::redo,
                                onSave = viewModel::saveOpenFile
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatPanel(
    state: WorkspaceUiState,
    onSelectProvider: (String) -> Unit,
    onSetModel: (String) -> Unit,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
    onResolvePending: (Boolean) -> Unit,
    onOpenProviders: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
    var draft by remember { mutableStateOf("") }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val activeProvider = state.activeProvider
    val hasConfiguredProvider = state.providers.any { it.hasApiKey || it.type == com.example.domain.model.ProviderType.OPENAI_COMPATIBLE && it.baseUrl.isNotBlank() }

    LaunchedEffect(state.messages.size, state.pendingChange) {
        val target = (state.messages.size + if (state.pendingChange != null) 1 else 0).coerceAtLeast(1) - 1
        if (target >= 0 && state.messages.isNotEmpty()) {
            listState.animateScrollToItem(target)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Provider & model selector bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                OutlinedButton(
                    onClick = { providerMenuExpanded = true },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("workspace_provider_picker"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.border),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = activeProvider?.displayName ?: stringResource(R.string.nav_providers),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = providerMenuExpanded,
                    onDismissRequest = { providerMenuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    state.providers.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Text("${p.displayName}${if (p.hasApiKey) "" else " (${stringResource(R.string.status_not_configured)})"}")
                            },
                            onClick = {
                                providerMenuExpanded = false
                                onSelectProvider(p.id)
                            }
                        )
                    }
                    HorizontalDivider(color = colors.border)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.workspace_configure_provider)) },
                        onClick = {
                            providerMenuExpanded = false
                            onOpenProviders()
                        }
                    )
                }
            }
            LtrMonoText(
                text = state.selectedModelId.ifBlank { stringResource(R.string.workspace_no_model) },
                color = if (state.selectedModelId.isNotBlank()) colors.muted else colors.accent,
                fontSize = 11,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (state.isStreaming) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.accent)
            }
        }
        HorizontalDivider(color = colors.border)

        if (!hasConfiguredProvider && state.messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                EmptyStateView(
                    icon = Icons.Outlined.Key,
                    title = stringResource(R.string.workspace_no_provider_title),
                    body = stringResource(R.string.workspace_no_provider_body),
                    action = {
                        Button(
                            onClick = onOpenProviders,
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(stringResource(R.string.workspace_configure_provider))
                        }
                    }
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.messages.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Outlined.Terminal,
                            title = state.project?.name ?: stringResource(R.string.app_name),
                            body = stringResource(R.string.workspace_chat_empty)
                        )
                    }
                } else {
                    items(state.messages, key = { it.id }) { msg ->
                        MessageBubble(msg)
                    }
                }

                // Inline pending file diff / delete confirmation card
                state.pendingChange?.let { pending ->
                    item(key = "pending_${pending.toolCallId}") {
                        PendingChangeApprovalCard(
                            pending = pending,
                            onApprove = { onResolvePending(true) },
                            onReject = { onResolvePending(false) }
                        )
                    }
                }

                if (state.iterationLimitHit) {
                    item {
                        CorbelCard(
                            backgroundColor = colors.accentSubtle,
                            borderColor = colors.accent.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.workspace_iteration_limit),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.accent,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (state.chatError != null || state.chatErrorText != null) {
                    item {
                        val errMsg = state.chatError?.let { localizeAiError(it) } ?: state.chatErrorText.orEmpty()
                        CorbelCard(
                            backgroundColor = colors.dangerSubtle,
                            borderColor = colors.danger.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Composer bar
        HorizontalDivider(color = colors.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_chat_input"),
                placeholder = { Text(stringResource(R.string.workspace_chat_placeholder), maxLines = 2) },
                maxLines = 4,
                shape = RoundedCornerShape(10.dp)
            )
            if (state.isStreaming) {
                Button(
                    onClick = onCancel,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("workspace_cancel_stream"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = stringResource(R.string.action_stop), modifier = Modifier.size(18.dp))
                }
            } else {
                Button(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        val toSend = draft
                        draft = ""
                        onSend(toSend)
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("workspace_send_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.action_send), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val colors = CorbelThemeTokens.colors
    val isUser = msg.role == ChatRole.USER

    CorbelCard(
        backgroundColor = if (isUser) colors.surfaceElevated else MaterialTheme.colorScheme.surface,
        borderColor = if (isUser) colors.border else colors.border,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(
                    label = if (isUser) "You" else msg.providerType?.displayName ?: stringResource(R.string.app_name),
                    textColor = if (isUser) MaterialTheme.colorScheme.onSurface else colors.accent,
                    backgroundColor = if (isUser) MaterialTheme.colorScheme.background else colors.accentSubtle,
                    borderColor = if (isUser) colors.border else colors.accent.copy(alpha = 0.3f)
                )
                Spacer(Modifier.weight(1f))
                if (msg.status == MessageStatus.STREAMING) {
                    Text(
                        stringResource(R.string.workspace_streaming),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent
                    )
                } else if (msg.status == MessageStatus.CANCELLED) {
                    Text(
                        stringResource(R.string.workspace_cancelled),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted
                    )
                } else if (msg.inputTokens > 0 || msg.outputTokens > 0) {
                    Text(
                        stringResource(R.string.workspace_tokens_used, msg.inputTokens, msg.outputTokens),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted
                    )
                }
            }

            if (msg.text.isNotEmpty()) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            msg.toolCalls.forEach { tc ->
                ToolCallTraceCard(tc)
            }

            if (msg.status == MessageStatus.ERROR && !msg.errorMessage.isNullOrBlank()) {
                Text(
                    text = msg.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger
                )
            }
        }
    }
}

@Composable
private fun ToolCallTraceCard(tc: ToolCallRecord) {
    val colors = CorbelThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }
    val statusColor = when (tc.status) {
        "done" -> colors.success
        "rejected" -> colors.accent
        "error" -> colors.danger
        else -> colors.muted
    }
    CorbelCard(
        onClick = { expanded = !expanded },
        backgroundColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Terminal, contentDescription = null, tint = statusColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                LtrMonoText(text = tc.name, fontSize = 11, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(6.dp))
                tc.resultSummary?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } ?: Spacer(Modifier.weight(1f))
                StatusBadge(label = tc.status, textColor = statusColor, isMonospace = true)
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(150)),
                exit = shrinkVertically(tween(150))
            ) {
                LtrMonoText(
                    text = tc.argumentsJson.take(600),
                    fontSize = 10,
                    color = colors.muted,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun PendingChangeApprovalCard(
    pending: PendingFileChange,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
    val isDelete = pending.type == PendingChangeType.DELETE
    val title = when (pending.type) {
        PendingChangeType.CREATE -> stringResource(R.string.workspace_pending_create)
        PendingChangeType.EDIT -> stringResource(R.string.workspace_pending_write)
        PendingChangeType.DELETE -> stringResource(R.string.workspace_pending_delete)
    }

    CorbelCard(
        borderColor = if (isDelete) colors.danger else colors.accent,
        backgroundColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_diff_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isDelete) Icons.Outlined.Delete else Icons.Outlined.Difference,
                    contentDescription = null,
                    tint = if (isDelete) colors.danger else colors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (!isDelete) {
                    Text("+${pending.additions}", style = MaterialTheme.typography.labelSmall, color = colors.diffAddText)
                    Spacer(Modifier.width(6.dp))
                    Text("-${pending.deletions}", style = MaterialTheme.typography.labelSmall, color = colors.diffRemoveText)
                }
            }

            LtrMonoText(text = pending.path, fontSize = 12, color = if (isDelete) colors.danger else colors.accent)

            if (isDelete) {
                Text(
                    text = stringResource(R.string.workspace_pending_delete_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted
                )
            } else {
                Text(
                    text = stringResource(R.string.workspace_edit_approval_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted
                )
                UnifiedDiffView(lines = pending.diffLines)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pending_reject_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_reject), color = MaterialTheme.colorScheme.onSurface)
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pending_approve_button"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDelete) colors.danger else MaterialTheme.colorScheme.primary,
                        contentColor = if (isDelete) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isDelete) stringResource(R.string.action_confirm) else stringResource(R.string.action_approve))
                }
            }
        }
    }
}
