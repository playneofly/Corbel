package com.example.feature.build

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.CorbelCard
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.StatusBadge
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.domain.build.BuildRunner

/**
 * Honest "not available yet" Build Console — never fakes compilation output, logs, or APKs.
 */
@Composable
fun BuildConsoleScreen(
    buildRunner: BuildRunner,
    projectName: String?,
    onBack: () -> Unit,
    onOpenGitHub: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("build_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Text(stringResource(R.string.build_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                StatusBadge(
                    label = buildRunner.statusSummary,
                    textColor = colors.accent,
                    backgroundColor = colors.accentSubtle,
                    borderColor = colors.accent.copy(alpha = 0.35f)
                )
            }

            CorbelCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Build,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.build_unavailable_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = stringResource(R.string.build_unavailable_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                    CorbelCard(
                        backgroundColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LtrMonoText(
                                text = stringResource(R.string.build_runner_contract),
                                color = colors.accent,
                                fontSize = 11
                            )
                            LtrMonoText(
                                text = "isAvailable = ${buildRunner.isAvailable}",
                                color = colors.muted,
                                fontSize = 11
                            )
                            if (projectName != null) {
                                LtrMonoText(
                                    text = "project = \"$projectName\"",
                                    color = colors.muted,
                                    fontSize = 11
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.build_current_workaround),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted
                    )
                    OutlinedButton(
                        onClick = onOpenGitHub,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("build_open_github"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.workspace_menu_github), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/**
 * Honest "not available yet" Preview screen — never renders simulated app screens.
 */
@Composable
fun PreviewScreen(
    projectName: String?,
    onBack: () -> Unit
) {
    val colors = CorbelThemeTokens.colors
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("preview_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Text(stringResource(R.string.preview_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                StatusBadge(label = stringResource(R.string.home_build_unavailable))
            }

            CorbelCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Smartphone,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.preview_unavailable_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = stringResource(R.string.preview_unavailable_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                    if (projectName != null) {
                        StatusBadge(label = projectName, isMonospace = true)
                    }
                }
            }
        }
    }
}
