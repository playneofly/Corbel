package com.example.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode

// Exact Corbel Dark Palette
val DarkBackground = Color(0xFF0E1116)
val DarkSurface = Color(0xFF161B22)
val DarkSurfaceElevated = Color(0xFF1C2128)
val DarkBorder = Color(0xFF262D36)
val DarkText = Color(0xFFE6EDF3)
val DarkMuted = Color(0xFF8B949E)
val DarkAmber = Color(0xFFF2A93B)
val DarkAmberSubtle = Color(0xFF2B2214)

// Calm Architectural Light Palette
val LightBackground = Color(0xFFF6F8FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFEEF2F6)
val LightBorder = Color(0xFFD0D7DE)
val LightText = Color(0xFF1F2328)
val LightMuted = Color(0xFF656D76)
val LightAmber = Color(0xFFB86B00)
val LightAmberSubtle = Color(0xFFFFF3DF)

@Immutable
data class CorbelExtendedColors(
    val border: Color,
    val surfaceElevated: Color,
    val muted: Color,
    val accent: Color,
    val accentSubtle: Color,
    val diffAddBg: Color,
    val diffAddText: Color,
    val diffRemoveBg: Color,
    val diffRemoveText: Color,
    val diffHeaderBg: Color,
    val diffHeaderText: Color,
    val success: Color,
    val successSubtle: Color,
    val danger: Color,
    val dangerSubtle: Color,
    val syntaxKeyword: Color,
    val syntaxString: Color,
    val syntaxComment: Color,
    val syntaxNumber: Color,
    val syntaxType: Color,
    val syntaxAnnotation: Color
)

private val DarkExtended = CorbelExtendedColors(
    border = DarkBorder,
    surfaceElevated = DarkSurfaceElevated,
    muted = DarkMuted,
    accent = DarkAmber,
    accentSubtle = DarkAmberSubtle,
    diffAddBg = Color(0xFF12261E),
    diffAddText = Color(0xFF56D364),
    diffRemoveBg = Color(0xFF2D1619),
    diffRemoveText = Color(0xFFFF7B72),
    diffHeaderBg = Color(0xFF1B2430),
    diffHeaderText = Color(0xFF79C0FF),
    success = Color(0xFF3FB950),
    successSubtle = Color(0xFF12261E),
    danger = Color(0xFFF85149),
    dangerSubtle = Color(0xFF2D1619),
    syntaxKeyword = Color(0xFFFF7B72),
    syntaxString = Color(0xFFA5D6FF),
    syntaxComment = Color(0xFF8B949E),
    syntaxNumber = Color(0xFF79C0FF),
    syntaxType = Color(0xFFF2A93B),
    syntaxAnnotation = Color(0xFFD2A8FF)
)

private val LightExtended = CorbelExtendedColors(
    border = LightBorder,
    surfaceElevated = LightSurfaceElevated,
    muted = LightMuted,
    accent = LightAmber,
    accentSubtle = LightAmberSubtle,
    diffAddBg = Color(0xFFE6FFEC),
    diffAddText = Color(0xFF116329),
    diffRemoveBg = Color(0xFFFFEBE9),
    diffRemoveText = Color(0xFFCF222E),
    diffHeaderBg = Color(0xFFDDF4FF),
    diffHeaderText = Color(0xFF0969DA),
    success = Color(0xFF1A7F37),
    successSubtle = Color(0xFFE6FFEC),
    danger = Color(0xFFCF222E),
    dangerSubtle = Color(0xFFFFEBE9),
    syntaxKeyword = Color(0xFFCF222E),
    syntaxString = Color(0xFF0A3069),
    syntaxComment = Color(0xFF6E7781),
    syntaxNumber = Color(0xFF0550AE),
    syntaxType = Color(0xFF953800),
    syntaxAnnotation = Color(0xFF8250DF)
)

val LocalCorbelColors = staticCompositionLocalOf { DarkExtended }

val CorbelShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn, FontWeight.Normal),
    Font(R.font.vazirmatn, FontWeight.Medium),
    Font(R.font.vazirmatn, FontWeight.SemiBold),
    Font(R.font.vazirmatn, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold)
)

private fun buildTypography(bodyFont: FontFamily): Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    ),
    labelSmall = TextStyle(
        fontFamily = bodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp
    )
)

private val CorbelDarkColorScheme = darkColorScheme(
    primary = DarkAmber,
    onPrimary = DarkBackground,
    primaryContainer = DarkAmberSubtle,
    onPrimaryContainer = DarkAmber,
    secondary = DarkMuted,
    onSecondary = DarkBackground,
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = DarkText,
    background = DarkBackground,
    onBackground = DarkText,
    surface = DarkSurface,
    onSurface = DarkText,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkMuted,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = Color(0xFFF85149),
    onError = DarkBackground,
    errorContainer = Color(0xFF2D1619),
    onErrorContainer = Color(0xFFFF7B72)
)

private val CorbelLightColorScheme = lightColorScheme(
    primary = LightAmber,
    onPrimary = Color.White,
    primaryContainer = LightAmberSubtle,
    onPrimaryContainer = LightAmber,
    secondary = LightMuted,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceElevated,
    onSecondaryContainer = LightText,
    background = LightBackground,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightMuted,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = Color(0xFFCF222E),
    onError = Color.White,
    errorContainer = Color(0xFFFFEBE9),
    onErrorContainer = Color(0xFFCF222E)
)

@Composable
fun CorbelTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (useDark) CorbelDarkColorScheme else CorbelLightColorScheme
    val extended = if (useDark) DarkExtended else LightExtended
    val bodyFont = if (language == AppLanguage.PERSIAN) VazirmatnFontFamily else InterFontFamily

    CompositionLocalProvider(LocalCorbelColors provides extended) {
        MaterialTheme(
            colorScheme = colors,
            typography = buildTypography(bodyFont),
            shapes = CorbelShapes,
            content = content
        )
    }
}

object CorbelThemeTokens {
    val colors: CorbelExtendedColors
        @Composable get() = LocalCorbelColors.current
}
