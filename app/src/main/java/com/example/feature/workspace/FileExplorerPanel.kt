package com.example.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrBlock
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.core.util.FormatUtils
import com.example.domain.model.ProjectFileNode

@Composable
fun FileExplorerPanel(
    state: WorkspaceUiState,
    onNavigateDir: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenFile: (String) -> Unit,
    onSearchChanged: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    val colors = CorbelThemeTokens.colors
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectFileNode?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectFileNode?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.currentDir.isNotEmpty()) {
                IconButton(onClick = onNavigateUp, modifier = Modifier.testTag("files_up_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
            LtrMonoText(
                text = if (state.currentDir.isEmpty()) "/" else "/${state.currentDir}",
                color = colors.accent,
                fontSize = 12,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            IconButton(
                onClick = { showNewFileDialog = true },
                modifier = Modifier.testTag("files_new_file_button")
            ) {
                Icon(Icons.Outlined.NoteAdd, contentDescription = stringResource(R.string.files_new_file), tint = colors.muted)
            }
            IconButton(
                onClick = { showNewFolderDialog = true },
                modifier = Modifier.testTag("files_new_folder_button")
            ) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.files_new_folder), tint = colors.muted)
            }
        }

        // Search input
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChanged,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("files_search_input"),
            placeholder = { Text(stringResource(R.string.files_search_hint)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.muted) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp)
        )

        state.fileError?.let { err ->
            Text(
                text = err,
                color = colors.danger,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        if (state.searchQuery.isNotBlank()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Text(
                        text = stringResource(R.string.files_content_matches, state.searchResults.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted
                    )
                }
                items(state.searchResults, key = { "${it.path}:${it.lineNumber}" }) { hit ->
                    CorbelCard(
                        onClick = { onOpenFile(hit.path) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            LtrMonoText(text = "${hit.path}:${hit.lineNumber}", color = colors.accent, fontSize = 11)
                            Spacer(Modifier.height(2.dp))
                            LtrMonoText(text = hit.lineContent, color = colors.muted, fontSize = 11, maxLines = 2)
                        }
                    }
                }
            }
        } else if (state.files.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.FolderOpen,
                title = stringResource(R.string.files_empty),
                body = ""
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(state.files, key = { it.path }) { node ->
                    val isSelected = !node.isDirectory && node.path == state.openFilePath
                    CorbelCard(
                        onClick = {
                            if (node.isDirectory) onNavigateDir(node.path) else onOpenFile(node.path)
                        },
                        backgroundColor = if (isSelected) colors.accentSubtle else MaterialTheme.colorScheme.surface,
                        borderColor = if (isSelected) colors.accent else colors.border,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("file_node_${node.path}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (node.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = if (node.isDirectory) colors.accent else colors.muted,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                LtrMonoText(
                                    text = node.name,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12,
                                    maxLines = 1
                                )
                                if (!node.isDirectory) {
                                    Text(
                                        text = FormatUtils.formatBytes(node.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted
                                    )
                                }
                            }
                            IconButton(onClick = { renameTarget = node }) {
                                Icon(
                                    Icons.Outlined.DriveFileRenameOutline,
                                    contentDescription = stringResource(R.string.action_rename),
                                    tint = colors.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = { deleteTarget = node }) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = colors.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        PathInputDialog(
            title = stringResource(R.string.files_new_file),
            label = stringResource(R.string.files_path_label),
            placeholder = "src/Example.kt",
            confirmLabel = stringResource(R.string.action_create),
            onDismiss = { showNewFileDialog = false },
            onConfirm = { path ->
                showNewFileDialog = false
                onCreateFile(path)
            }
        )
    }

    if (showNewFolderDialog) {
        PathInputDialog(
            title = stringResource(R.string.files_new_folder),
            label = stringResource(R.string.files_path_label),
            placeholder = "src/utils",
            confirmLabel = stringResource(R.string.action_create),
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { path ->
                showNewFolderDialog = false
                onCreateFolder(path)
            }
        )
    }

    renameTarget?.let { target ->
        PathInputDialog(
            title = stringResource(R.string.action_rename),
            label = stringResource(R.string.files_rename_label),
            initialValue = target.name,
            confirmLabel = stringResource(R.string.action_save),
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRename(target.path, newName)
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.files_delete_title, target.name)) },
            text = { Text(stringResource(R.string.files_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget = null
                        onDelete(target.path)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PathInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    placeholder: String = "",
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            LtrBlock {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(label) },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
