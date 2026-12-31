package com.example.feature.projects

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.data.repository.GitHubRepository
import com.example.data.repository.ProjectRepository
import com.example.domain.model.GitHubBranch
import com.example.domain.model.GitHubRepo
import com.example.domain.model.Project
import com.example.feature.home.ProjectRowCard
import kotlinx.coroutines.launch

@Composable
fun ProjectsListScreen(
    projects: List<Project>,
    isRtl: Boolean,
    onNewProject: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit
) {
    val colors = CorbelThemeTokens.colors
    var query by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }

    val filtered = remember(projects, query) {
        if (query.isBlank()) projects
        else projects.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.language.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
        }
    }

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
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.projects_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onNewProject,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("projects_new_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_new_project))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("projects_search_input"),
                placeholder = { Text(stringResource(R.string.projects_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.muted) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.FolderOpen,
                    title = if (projects.isEmpty()) stringResource(R.string.home_no_projects_title) else stringResource(R.string.projects_empty),
                    body = stringResource(R.string.home_no_projects_body)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { project ->
                        ProjectRowCard(
                            project = project,
                            isRtl = isRtl,
                            onClick = { onOpenProject(project) },
                            trailingAction = {
                                IconButton(
                                    onClick = { deleteTarget = project },
                                    modifier = Modifier.testTag("delete_project_${project.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = colors.muted
                                    )
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.projects_delete_title)) },
            text = { Text(stringResource(R.string.projects_delete_message, target.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProject(target)
                        deleteTarget = null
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewProjectScreen(
    projectRepository: ProjectRepository,
    gitHubRepository: GitHubRepository,
    hasGitHubToken: Boolean,
    onBack: () -> Unit,
    onProjectCreated: (Project) -> Unit
) {
    val colors = CorbelThemeTokens.colors
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("Kotlin") }
    var framework by remember { mutableStateOf("Jetpack Compose") }
    var langExpanded by remember { mutableStateOf(false) }

    var useGitHub by remember { mutableStateOf(false) }
    var repos by remember { mutableStateOf<List<GitHubRepo>>(emptyList()) }
    var selectedRepo by remember { mutableStateOf<GitHubRepo?>(null) }
    var branches by remember { mutableStateOf<List<GitHubBranch>>(emptyList()) }
    var selectedBranch by remember { mutableStateOf("") }
    var loadingRepos by remember { mutableStateOf(false) }
    var isCreating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val languageOptions = listOf("Kotlin", "TypeScript", "JavaScript", "Python", "HTML", "Other")
    val nameRequiredText = stringResource(R.string.new_project_name_required)

    LaunchedEffect(useGitHub) {
        if (useGitHub && hasGitHubToken && repos.isEmpty()) {
            loadingRepos = true
            errorMessage = null
            gitHubRepository.listRepositories()
                .onSuccess { repos = it }
                .onFailure { errorMessage = it.message }
            loadingRepos = false
        }
    }

    LaunchedEffect(selectedRepo) {
        val repo = selectedRepo ?: return@LaunchedEffect
        selectedBranch = repo.defaultBranch
        if (name.isBlank()) name = repo.name
        if (description.isBlank() && !repo.description.isNullOrBlank()) description = repo.description
        gitHubRepository.listBranches(repo.owner, repo.name)
            .onSuccess { list ->
                branches = list
                if (list.isNotEmpty() && list.none { it.name == selectedBranch }) {
                    selectedBranch = list.first().name
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("new_project_back")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
                Text(
                    text = stringResource(R.string.new_project_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorMessage = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_project_name_input"),
                label = { Text(stringResource(R.string.new_project_name)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_project_desc_input"),
                label = { Text(stringResource(R.string.new_project_description)) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp)
            )

            ExposedDropdownMenuBox(
                expanded = langExpanded,
                onExpandedChange = { langExpanded = !langExpanded }
            ) {
                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryEditable),
                    label = { Text(stringResource(R.string.new_project_language)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )
                ExposedDropdownMenu(
                    expanded = langExpanded,
                    onDismissRequest = { langExpanded = false }
                ) {
                    languageOptions.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                language = option
                                framework = when (option) {
                                    "Kotlin" -> "Jetpack Compose"
                                    "TypeScript", "JavaScript" -> "Node / React"
                                    "Python" -> "FastAPI"
                                    "HTML" -> "Static Web"
                                    else -> ""
                                }
                                langExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = framework,
                onValueChange = { framework = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.new_project_framework)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )

            // Optional GitHub import
            CorbelCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.new_project_github_optional),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !useGitHub, onClick = { useGitHub = false })
                        Text(stringResource(R.string.new_project_github_none), style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = useGitHub,
                            enabled = hasGitHubToken,
                            onClick = { useGitHub = true }
                        )
                        Text(
                            text = if (hasGitHubToken) {
                                stringResource(R.string.new_project_pick_repo)
                            } else {
                                "${stringResource(R.string.new_project_pick_repo)} (${stringResource(R.string.home_github_missing)})"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasGitHubToken) MaterialTheme.colorScheme.onSurface else colors.muted
                        )
                    }

                    if (useGitHub && hasGitHubToken) {
                        if (loadingRepos) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.status_loading), style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            repos.take(15).forEach { repo ->
                                val isSelected = selectedRepo?.fullName == repo.fullName
                                CorbelCard(
                                    onClick = { selectedRepo = repo },
                                    backgroundColor = if (isSelected) colors.accentSubtle else MaterialTheme.colorScheme.background,
                                    borderColor = if (isSelected) colors.accent else colors.border,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LtrMonoText(text = repo.fullName, fontSize = 12, modifier = Modifier.weight(1f))
                                        Text(
                                            text = if (repo.isEmpty) stringResource(R.string.github_empty_repo) else repo.defaultBranch,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.muted
                                        )
                                    }
                                }
                            }
                            if (selectedRepo != null) {
                                OutlinedTextField(
                                    value = selectedBranch,
                                    onValueChange = { selectedBranch = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.new_project_branch)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            errorMessage?.let { err ->
                CorbelCard(
                    backgroundColor = colors.dangerSubtle,
                    borderColor = colors.danger.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        color = colors.danger,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurface)
                }
                Button(
                    enabled = !isCreating,
                    onClick = {
                        if (name.isBlank()) {
                            errorMessage = nameRequiredText
                            return@Button
                        }
                        isCreating = true
                        errorMessage = null
                        scope.launch {
                            val repo = if (useGitHub) selectedRepo else null
                            val project = projectRepository.createProject(
                                name = name,
                                description = description,
                                language = language.ifBlank { "Kotlin" },
                                framework = framework,
                                createStarterFiles = (repo == null)
                            )
                            if (repo != null) {
                                val branch = selectedBranch.ifBlank { repo.defaultBranch }
                                val importRes = gitHubRepository.importIntoProject(
                                    project, repo.owner, repo.name, branch
                                )
                                if (importRes.isFailure) {
                                    errorMessage = importRes.exceptionOrNull()?.message
                                    isCreating = false
                                    return@launch
                                }
                            }
                            isCreating = false
                            onProjectCreated(projectRepository.getProject(project.id) ?: project)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("new_project_create_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isCreating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (useGitHub && selectedRepo != null) stringResource(R.string.new_project_importing)
                            else stringResource(R.string.status_loading)
                        )
                    } else {
                        Text(stringResource(R.string.action_create))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
