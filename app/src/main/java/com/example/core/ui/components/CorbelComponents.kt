package com.example.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.diff.DiffLine
import com.example.core.diff.DiffLineType
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.core.ui.theme.JetBrainsMonoFontFamily
import com.example.domain.ai.AiError

/** Flat bordered 10dp Corbel surface container — no glow, no gradients. */
@Composable
fun CorbelCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = CorbelThemeTokens.colors.border,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun CorbelLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Image(
        painter = painterResource(id = R.drawable.ic_corbel_logo),
        contentDescription = stringResource(R.string.app_name),
        modifier = modifier.size(size)
    )
}

@Composable
fun StatusBadge(
    label: String,
    textColor: Color = CorbelThemeTokens.colors.muted,
    backgroundColor: Color = CorbelThemeTokens.colors.surfaceElevated,
    borderColor: Color = CorbelThemeTokens.colors.border,
    isMonospace: Boolean = false
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = if (isMonospace) JetBrainsMonoFontFamily else MaterialTheme.typography.labelSmall.fontFamily
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Forces LTR directionality for code, diffs, paths, URLs, and model IDs inside RTL Persian UI. */
@Composable
fun LtrBlock(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        content()
    }
}

@Composable
fun LtrMonoText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = Int.MAX_VALUE,
    fontSize: Int = 12,
    fontWeight: FontWeight = FontWeight.Normal
) {
    LtrBlock {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = fontSize.sp,
            lineHeight = (fontSize + 5).sp,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(CorbelThemeTokens.colors.surfaceElevated)
                .border(1.dp, CorbelThemeTokens.colors.border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CorbelThemeTokens.colors.muted,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = CorbelThemeTokens.colors.muted
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun UnifiedDiffView(
    lines: List<DiffLine>,
    modifier: Modifier = Modifier,
    maxVisibleLines: Int = 180
) {
    val colors = CorbelThemeTokens.colors
    val visible = if (lines.size > maxVisibleLines) lines.take(maxVisibleLines) else lines
    LtrBlock {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.background)
                .horizontalScroll(rememberScrollState())
        ) {
            for (line in visible) {
                val (bg, fg, prefix) = when (line.type) {
                    DiffLineType.ADD -> Triple(colors.diffAddBg, colors.diffAddText, "+")
                    DiffLineType.REMOVE -> Triple(colors.diffRemoveBg, colors.diffRemoveText, "-")
                    DiffLineType.HEADER -> Triple(colors.diffHeaderBg, colors.diffHeaderText, "")
                    DiffLineType.CONTEXT -> Triple(Color.Transparent, colors.muted, " ")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (line.type != DiffLineType.HEADER) {
                        Text(
                            text = (line.oldLineNumber?.toString() ?: "").padStart(3),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = colors.muted.copy(alpha = 0.65f),
                            modifier = Modifier.width(28.dp)
                        )
                        Text(
                            text = (line.newLineNumber?.toString() ?: "").padStart(3),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = colors.muted.copy(alpha = 0.65f),
                            modifier = Modifier.width(28.dp)
                        )
                    }
                    Text(
                        text = if (line.type == DiffLineType.HEADER) line.content else "$prefix ${line.content}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = fg,
                        softWrap = false
                    )
                }
            }
            if (lines.size > maxVisibleLines) {
                Text(
                    text = "… ${lines.size - maxVisibleLines} more lines",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = colors.muted,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}

@Composable
fun localizeAiError(error: AiError): String = when (error) {
    is AiError.AuthError -> stringResource(R.string.error_auth)
    is AiError.RateLimited -> {
        if (error.retryAfterSeconds != null) {
            stringResource(R.string.error_rate_limit_retry, error.retryAfterSeconds)
        } else {
            stringResource(R.string.error_rate_limit)
        }
    }
    is AiError.Overloaded -> stringResource(R.string.error_overloaded)
    is AiError.UnsupportedRegion -> stringResource(R.string.error_region)
    is AiError.TokenLimit -> stringResource(R.string.error_token_limit)
    is AiError.NoNetwork -> stringResource(R.string.error_no_network)
    is AiError.InsecureUrl -> stringResource(R.string.error_insecure_url)
    is AiError.Cancelled -> stringResource(R.string.error_cancelled)
    is AiError.InvalidResponse -> "${stringResource(R.string.error_invalid_response)} ${error.technicalDetail.take(120)}"
    is AiError.Unknown -> error.technicalDetail.ifBlank { stringResource(R.string.error_invalid_response) }
}
