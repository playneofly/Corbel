package com.example.feature.github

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
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.diff.UnifiedDiff
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.LtrBlock
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.components.UnifiedDiffView
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.data.github.GitHubRemoteAheadException
import com.example.data.repository.GitHubRepository
import com.example.data.repository.ProjectRepository
import com.example.domain.model.GitHubRepo
import com.example.domain.model.GitHubUser
import com.example.domain.model.LocalGitChange
import com.example.domain.model.Project
import kotlinx.coroutines.launch

@Composable
fun GitHubScreen(
    gitHubRepository: GitHubRepository,
    projectRepository: ProjectRepository,
    hasToken: Boolean,
    activeProject: Project? = null,
    onBack: (() -> Unit)? = null,
    onProjectImported: (Project) -> Unit = {}
) {
    val colors = CorbelThemeTokens.colors
    val scope = rememberCoroutineScope()

    var tokenInput by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var verifiedUser by remember { mutableStateOf<GitHubUser?>(null) }
    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusSuccess by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }

    // Project sync state
    var localChanges by remember { mutableStateOf<List<LocalGitChange>>(emptyList()) }
    var expandedDiffPaths by remember { mutableStateOf(setOf<String>()) }
    var commitMessage by remember { mutableStateOf("") }
    var showPushConfirm by remember { mutableStateOf(false) }
    var showPullConfirm by remember { mutableStateOf(false) }

    val signedInFmt = stringResource(R.string.github_signed_in_as)
    val pushSuccessFmt = stringResource(R.string.github_push_success)
    val pullSuccessFmt = stringResource(R.string.github_pull_success)
    val upToDateMsg = stringResource(R.string.github_up_to_date)
    val remoteAheadMsg = stringResource(R.string.github_remote_ahead)

    LaunchedEffect(activeProject?.id, activeProject?.updatedAt) {
        if (activeProject != null) {
            localChanges = gitHubRepository.detectLocalChanges(activeProject)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("github_back_button")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeProject != null) stringResource(R.string.github_sync_title) else stringResource(R.string.github_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (activeProject != null) {
                            Text(activeProject.name, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                    }
                    StatusBadge(
                        label = if (hasToken) stringResource(R.string.home_github_configured) else stringResource(R.string.home_github_missing),
                        textColor = if (hasToken) colors.success else colors.muted,
                        backgroundColor = if (hasToken) colors.successSubtle else colors.surfaceElevated,
                        borderColor = if (hasToken) colors.success.copy(alpha = 0.3f) else colors.border
                    )
                }
            }

            // PAT section
            item {
                CorbelCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.github_token_section), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(stringResource(R.string.github_token_note), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        LtrBlock {
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_token_input"),
                                placeholder = { Text(stringResource(R.string.github_token_hint)) },
                                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showToken = !showToken }) {
                                        Icon(
                                            if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = null,
                                            tint = colors.muted
                                        )
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !isBusy,
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        statusSuccess = null
                                        statusError = null
                                        if (tokenInput.isNotBlank()) {
                                            gitHubRepository.saveToken(tokenInput)
                                            tokenInput = ""
                                        }
                                        gitHubRepository.verifyToken()
                                            .onSuccess { user ->
                                                verifiedUser = user
                                                statusSuccess = String.format(signedInFmt, user.login)
                                            }
                                            .onFailure { statusError = it.message }
                                        isBusy = false
                                    }
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("github_verify_button"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text(stringResource(R.string.github_verify_token))
                            }
                            if (hasToken) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            gitHubRepository.clearToken()
                                            verifiedUser = null
                                            repos = emptyList()
                                        }
                                    },
                                    modifier = Modifier.height(48.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colors.border)
                                ) {
                                    Text(stringResource(R.string.action_clear), color = colors.danger)
                                }
                            }
                        }
                        verifiedUser?.let { u ->
                            LtrMonoText(
                                text = String.format(signedInFmt, u.login),
                                color = colors.success,
                                fontSize = 11
                            )
                        }
                    }
                }
            }

            // Status banners
            statusSuccess?.let { msg ->
                item {
                    CorbelCard(
                        backgroundColor = colors.successSubtle,
                        borderColor = colors.success.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, color = colors.success, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            statusError?.let { msg ->
                item {
                    CorbelCard(
                        backgroundColor = colors.dangerSubtle,
                        borderColor = colors.danger.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, color = colors.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Active project sync panel
            if (activeProject != null) {
                item {
                    CorbelCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!activeProject.isGitHubLinked) {
                                Text(stringResource(R.string.github_not_linked), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(R.string.github_link_prompt), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    LtrMonoText(
                                        text = "${activeProject.fullRepoName} (${activeProject.githubBranch ?: "main"})",
                                        fontSize = 12,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = {
                                        scope.launch {
                                            localChanges = gitHubRepository.detectLocalChanges(activeProject)
                                        }
                                    }) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh), tint = colors.muted)
                                    }
                                }

                                if (activeProject.githubBaseSha == null) {
                                    CorbelCard(
                                        backgroundColor = colors.accentSubtle,
                                        borderColor = colors.accent.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = stringResource(R.string.github_first_file_notice),
                                            color = colors.accent,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = "${stringResource(R.string.github_changed_files)} (${localChanges.size})",
                                    style = MaterialTheme.typography.titleSmall
                                )

                                if (localChanges.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.github_no_changes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.muted
                                    )
                                } else {
                                    localChanges.forEach { change ->
                                        val expanded = change.path in expandedDiffPaths
                                        val lines = remember(change.unifiedDiff) {
                                            UnifiedDiff.parseUnified(change.unifiedDiff)
                                        }
                                        CorbelCard(
                                            onClick = {
                                                expandedDiffPaths = if (expanded) expandedDiffPaths - change.path else expandedDiffPaths + change.path
                                            },
                                            backgroundColor = MaterialTheme.colorScheme.background,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    StatusBadge(label = change.type.name)
                                                    Spacer(Modifier.width(8.dp))
                                                    LtrMonoText(text = change.path, fontSize = 11, modifier = Modifier.weight(1f), maxLines = 1)
                                                    Text("+${change.additions}", style = MaterialTheme.typography.labelSmall, color = colors.diffAddText)
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("-${change.deletions}", style = MaterialTheme.typography.labelSmall, color = colors.diffRemoveText)
                                                }
                                                AnimatedVisibility(
                                                    visible = expanded,
                                                    enter = expandVertically(tween(180)),
                                                    exit = shrinkVertically(tween(180))
                                                ) {
                                                    UnifiedDiffView(lines = lines, modifier = Modifier.padding(top = 8.dp))
                                                }
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = commitMessage,
                                        onValueChange = { commitMessage = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("github_commit_message"),
                                        label = { Text(stringResource(R.string.github_commit_message)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        enabled = !isBusy && hasToken,
                                        onClick = { showPullConfirm = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("github_pull_button"),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, colors.border)
                                    ) {
                                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.github_pull), color = MaterialTheme.colorScheme.onSurface)
                                    }
                                    Button(
                                        enabled = !isBusy && hasToken && localChanges.isNotEmpty(),
                                        onClick = { showPushConfirm = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("github_push_button"),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.github_push))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Repositories list
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.github_repos_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        enabled = !isBusy && hasToken,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                statusError = null
                                gitHubRepository.listRepositories()
                                    .onSuccess { repos = it }
                                    .onFailure { statusError = it.message }
                                isBusy = false
                            }
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("github_load_repos_button"),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        if (isBusy) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.github_load_repos), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            items(repos, key = { it.fullName }) { repo ->
                CorbelCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            LtrMonoText(text = repo.fullName, fontSize = 12)
                            if (!repo.description.isNullOrBlank()) {
                                Text(repo.description, style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1)
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusBadge(label = repo.defaultBranch, isMonospace = true)
                                if (repo.isEmpty) {
                                    StatusBadge(
                                        label = stringResource(R.string.github_empty_repo),
                                        textColor = colors.accent,
                                        backgroundColor = colors.accentSubtle
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    statusError = null
                                    val target = activeProject ?: projectRepository.createProject(
                                        name = repo.name,
                                        description = repo.description.orEmpty(),
                                        language = "Kotlin",
                                        framework = "",
                                        createStarterFiles = false
                                    )
                                    gitHubRepository.importIntoProject(
                                        project = target,
                                        owner = repo.owner,
                                        repo = repo.name,
                                        branch = repo.defaultBranch
                                    ).onSuccess { count ->
                                        statusSuccess = String.format(pullSuccessFmt, count, repo.fullName)
                                        val refreshed = projectRepository.getProject(target.id) ?: target
                                        onProjectImported(refreshed)
                                    }.onFailure { err ->
                                        statusError = err.message
                                    }
                                    isBusy = false
                                }
                            },
                            modifier = Modifier.height(48.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colors.border)
                        ) {
                            Text(stringResource(R.string.github_import), color = colors.accent)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showPushConfirm && activeProject != null) {
        AlertDialog(
            onDismissRequest = { showPushConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.github_push_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.github_push_confirm_body,
                        localChanges.size,
                        activeProject.fullRepoName.orEmpty(),
                        activeProject.githubBranch ?: "main"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPushConfirm = false
                        scope.launch {
                            isBusy = true
                            statusError = null
                            statusSuccess = null
                            gitHubRepository.commitAndPush(activeProject, commitMessage, localChanges)
                                .onSuccess { res ->
                                    statusSuccess = String.format(
                                        pushSuccessFmt,
                                        res.newCommitSha.take(7),
                                        activeProject.githubBranch ?: "main"
                                    )
                                    commitMessage = ""
                                    localChanges = gitHubRepository.detectLocalChanges(
                                        projectRepository.getProject(activeProject.id) ?: activeProject
                                    )
                                }
                                .onFailure { err ->
                                    statusError = if (err is GitHubRemoteAheadException) remoteAheadMsg else err.message
                                }
                            isBusy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPushConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showPullConfirm && activeProject != null) {
        AlertDialog(
            onDismissRequest = { showPullConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.github_pull_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.github_pull_confirm_body,
                        activeProject.fullRepoName.orEmpty(),
                        activeProject.githubBranch ?: "main"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPullConfirm = false
                        scope.launch {
                            isBusy = true
                            statusError = null
                            statusSuccess = null
                            gitHubRepository.pull(activeProject)
                                .onSuccess { count ->
                                    statusSuccess = if (count == 0) upToDateMsg
                                    else String.format(pullSuccessFmt, count, activeProject.fullRepoName.orEmpty())
                                    localChanges = gitHubRepository.detectLocalChanges(
                                        projectRepository.getProject(activeProject.id) ?: activeProject
                                    )
                                }
                                .onFailure { statusError = it.message }
                            isBusy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPullConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
