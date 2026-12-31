package com.example.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.ui.components.EmptyStateView
import com.example.core.ui.components.LtrBlock
import com.example.core.ui.components.LtrMonoText
import com.example.core.ui.components.SyntaxHighlighter
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.core.ui.theme.JetBrainsMonoFontFamily

@Composable
fun CodeEditorPanel(
    state: WorkspaceUiState,
    onTextChanged: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: (String) -> Unit
) {
    val colors = CorbelThemeTokens.colors
    val openPath = state.openFilePath
    val savedMsg = stringResource(R.string.editor_saved_toast)

    if (openPath == null) {
        EmptyStateView(
            icon = Icons.Outlined.Code,
            title = stringResource(R.string.editor_no_file_title),
            body = stringResource(R.string.editor_no_file_body)
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Editor toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.isEditorDirty) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.accent)
                )
                Spacer(Modifier.width(6.dp))
            }
            LtrMonoText(
                text = openPath,
                fontSize = 12,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                enabled = state.canUndo,
                onClick = onUndo,
                modifier = Modifier.testTag("editor_undo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = stringResource(R.string.action_undo),
                    tint = if (state.canUndo) MaterialTheme.colorScheme.onSurface else colors.muted.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                enabled = state.canRedo,
                onClick = onRedo,
                modifier = Modifier.testTag("editor_redo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Redo,
                    contentDescription = stringResource(R.string.action_redo),
                    tint = if (state.canRedo) MaterialTheme.colorScheme.onSurface else colors.muted.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Button(
                enabled = state.isEditorDirty && !state.isBinaryFile,
                onClick = { onSave(savedMsg) },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("editor_save_button"),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_save))
            }
        }
        HorizontalDivider(color = colors.border)

        state.editorStatus?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = colors.success,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.successSubtle)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        if (state.isBinaryFile) {
            EmptyStateView(
                icon = Icons.Outlined.Code,
                title = stringResource(R.string.editor_binary_notice),
                body = openPath
            )
            return
        }

        val lines = remember(state.editorText) { state.editorText.split('\n') }
        val lineCount = lines.size.coerceAtLeast(1)
        val verticalScroll = rememberScrollState()
        val horizontalScroll = rememberScrollState()
        val highlightTransformation = remember(openPath, colors) {
            VisualTransformation { text ->
                TransformedText(
                    SyntaxHighlighter.highlight(text.text, openPath, colors),
                    OffsetMapping.Identity
                )
            }
        }

        // Code area is ALWAYS LTR even when UI is Persian RTL
        LtrBlock {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(verticalScroll)
                    .padding(vertical = 8.dp)
            ) {
                // Line numbers gutter
                Column(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 10.dp)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.End
                ) {
                    val gutterText = remember(lineCount) {
                        (1..lineCount).joinToString("\n")
                    }
                    Text(
                        text = gutterText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = colors.muted.copy(alpha = 0.65f)
                    )
                }

                // Editable syntax-highlighted buffer
                BasicTextField(
                    value = state.editorText,
                    onValueChange = onTextChanged,
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(horizontalScroll)
                        .padding(horizontal = 12.dp)
                        .testTag("code_editor_input"),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    visualTransformation = highlightTransformation
                )
            }
        }

        HorizontalDivider(color = colors.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.editor_lines_label, lineCount),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (state.isEditorDirty) stringResource(R.string.status_unsaved) else stringResource(R.string.status_saved),
                style = MaterialTheme.typography.labelSmall,
                color = if (state.isEditorDirty) colors.accent else colors.muted
            )
        }
    }
}
