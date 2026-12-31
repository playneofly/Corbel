package com.example.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.CorbelLogoMark
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.core.util.FormatUtils
import com.example.domain.model.Project
import com.example.domain.model.ProviderConfig

@Composable
fun HomeScreen(
    projects: List<Project>,
    providers: List<ProviderConfig>,
    hasGitHubToken: Boolean,
    isRtl: Boolean,
    onNewProject: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onOpenAllProjects: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenGitHub: () -> Unit,
    onOpenBuildConsole: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
    val defaultProvider = providers.firstOrNull { it.isDefault } ?: providers.firstOrNull { it.hasApiKey }
    val configuredCount = providers.count { it.hasApiKey }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with Corbel mark and crisp wordmark
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CorbelLogoMark(size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("home_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.nav_settings),
                            tint = colors.muted
                        )
                    }
                }
            }

            // Primary action bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onNewProject,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_new_project_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_new_project),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenProviders,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("home_providers_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.accent
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.nav_providers),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Workspace setup status matrix
            item {
                Text(
                    text = stringResource(R.string.home_quick_setup),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SetupStatusTile(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_status_provider"),
                        icon = Icons.Outlined.Key,
                        label = stringResource(R.string.home_ai_provider_label),
                        value = when {
                            defaultProvider != null && defaultProvider.hasApiKey -> defaultProvider.displayName
                            configuredCount > 0 -> "$configuredCount ready"
                            else -> stringResource(R.string.status_not_configured)
                        },
                        isReady = configuredCount > 0,
                        onClick = onOpenProviders
                    )
                    SetupStatusTile(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_status_github"),
                        icon = Icons.Outlined.CloudSync,
                        label = stringResource(R.string.home_github_label),
                        value = if (hasGitHubToken) {
                            stringResource(R.string.home_github_configured)
                        } else {
                            stringResource(R.string.home_github_missing)
                        },
                        isReady = hasGitHubToken,
                        onClick = onOpenGitHub
                    )
                    SetupStatusTile(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_status_build"),
                        icon = Icons.Outlined.Build,
                        label = stringResource(R.string.home_build_runner_label),
                        value = stringResource(R.string.home_build_unavailable),
                        isReady = false,
                        onClick = onOpenBuildConsole
                    )
                }
            }

            // Recent projects section header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.home_recent_projects),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (projects.size > 4) {
                        OutlinedButton(
                            onClick = onOpenAllProjects,
                            modifier = Modifier.testTag("home_view_all_projects"),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.home_view_all),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (projects.isEmpty()) {
                item {
                    CorbelCard {
                        EmptyStateView(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.home_no_projects_title),
                            body = stringResource(R.string.home_no_projects_body),
                            action = {
                                Button(
                                    onClick = onNewProject,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("empty_new_project_button"),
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
                        )
                    }
                }
            } else {
                items(projects.take(6), key = { it.id }) { project ->
                    ProjectRowCard(
                        project = project,
                        isRtl = isRtl,
                        onClick = { onOpenProject(project) }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SetupStatusTile(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isReady: Boolean,
    onClick: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
    CorbelCard(
        modifier = modifier,
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isReady) colors.success else colors.muted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isReady) colors.success else colors.border)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ProjectRowCard(
    project: Project,
    isRtl: Boolean,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val colors = CorbelThemeTokens.colors
    CorbelCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}"),
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accentSubtle)
                        .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (project.description.isNotBlank()) {
                        Text(
                            text = project.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailingAction != null) {
                    trailingAction()
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.action_open),
                        tint = colors.muted
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colors.border, thickness = 1.dp)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(
                    label = if (project.framework.isNotBlank()) "${project.language} / ${project.framework}" else project.language,
                    textColor = colors.accent,
                    backgroundColor = colors.accentSubtle,
                    borderColor = colors.accent.copy(alpha = 0.3f),
                    isMonospace = true
                )
                StatusBadge(
                    label = stringResource(R.string.home_files_count, project.fileCount)
                )
                if (project.changeCount > 0) {
                    StatusBadge(
                        label = stringResource(R.string.home_changes_count, project.changeCount)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = FormatUtils.formatTimestamp(project.updatedAt, isRtl),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted
                )
            }
            project.fullRepoName?.let { repo ->
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    LtrMonoText(
                        text = "$repo (${project.githubBranch ?: "main"})",
                        color = colors.muted,
                        fontSize = 11,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
