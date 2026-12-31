package com.example.feature.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.diff.UnifiedDiff
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.components.UnifiedDiffView
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.core.util.FormatUtils
import com.example.data.repository.ProjectRepository
import com.example.domain.model.ChangeAction
import com.example.domain.model.ChangeSource
import com.example.domain.model.HistoryEntry
import com.example.domain.model.Project
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(
    project: Project,
    projectRepository: ProjectRepository,
    isRtl: Boolean,
    onBack: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
    val scope = rememberCoroutineScope()
    val entries by projectRepository.observeHistory(project.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var expandedIds by remember { mutableStateOf(setOf<String>()) }
    var revertTarget by remember { mutableStateOf<HistoryEntry?>(null) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    val revertedMsgTemplate = stringResource(R.string.history_reverted)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("history_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleLarge)
                    Text(project.name, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }

            statusBanner?.let { msg ->
                CorbelCard(
                    backgroundColor = colors.successSubtle,
                    borderColor = colors.success.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = msg,
                        color = colors.success,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (entries.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.History,
                    title = stringResource(R.string.history_empty_title),
                    body = stringResource(R.string.history_empty_body)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val isExpanded = entry.id in expandedIds
                        val sourceLabel = when (entry.source) {
                            ChangeSource.AI -> stringResource(R.string.history_source_ai)
                            ChangeSource.USER -> stringResource(R.string.history_source_user)
                            ChangeSource.GITHUB -> stringResource(R.string.history_source_github)
                        }
                        val actionLabel = when (entry.action) {
                            ChangeAction.CREATE -> stringResource(R.string.history_action_create)
                            ChangeAction.EDIT -> stringResource(R.string.history_action_edit)
                            ChangeAction.DELETE -> stringResource(R.string.history_action_delete)
                            ChangeAction.REVERT -> stringResource(R.string.history_action_revert)
                            ChangeAction.GITHUB_PULL -> stringResource(R.string.history_action_pull)
                            ChangeAction.MANUAL_SAVE -> stringResource(R.string.history_action_save)
                        }
                        val diffLines = remember(entry.unifiedDiff) {
                            UnifiedDiff.parseUnified(entry.unifiedDiff)
                        }

                        CorbelCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                expandedIds = if (isExpanded) expandedIds - entry.id else expandedIds + entry.id
                            }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusBadge(
                                        label = sourceLabel,
                                        textColor = if (entry.source == ChangeSource.AI) colors.accent else colors.muted,
                                        backgroundColor = if (entry.source == ChangeSource.AI) colors.accentSubtle else colors.surfaceElevated,
                                        borderColor = if (entry.source == ChangeSource.AI) colors.accent.copy(alpha = 0.35f) else colors.border
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    StatusBadge(label = actionLabel)
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "+${entry.additions}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.diffAddText
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "-${entry.deletions}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.diffRemoveText
                                    )
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                        contentDescription = null,
                                        tint = colors.muted,
                                        modifier = Modifier
                                            .padding(start = 6.dp)
                                            .size(18.dp)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                LtrMonoText(
                                    text = entry.path,
                                    fontSize = 12,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = entry.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = FormatUtils.formatTimestamp(entry.timestamp, isRtl),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted
                                    )
                                }

                                AnimatedVisibility(
                                    visible = isExpanded,
                                    enter = expandVertically(tween(180)),
                                    exit = shrinkVertically(tween(180))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(top = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (diffLines.isNotEmpty()) {
                                            UnifiedDiffView(lines = diffLines)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            OutlinedButton(
                                                onClick = { revertTarget = entry },
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("revert_entry_${entry.id}"),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, colors.border)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Restore,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = colors.accent
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    stringResource(R.string.action_revert),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    revertTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { revertTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.history_revert_title)) },
            text = {
                Text(stringResource(R.string.history_revert_message, target.path, target.action.name.lowercase()))
            },
            confirmButton = {
                Button(
                    onClick = {
                        revertTarget = null
                        scope.launch {
                            projectRepository.revertHistoryEntry(project, target)
                                .onSuccess {
                                    statusBanner = String.format(revertedMsgTemplate, target.path)
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.action_revert))
                }
            },
            dismissButton = {
                TextButton(onClick = { revertTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
