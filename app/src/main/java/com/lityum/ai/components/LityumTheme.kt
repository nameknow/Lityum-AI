package com.lityum.ai.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ClaudeColors {
    val Background = Color(0xFF191815)
    val DrawerBg = Color(0xFF141310)
    val Surface = Color(0xFF21201C)
    val SurfaceElevated = Color(0xFF2B2A25)
    val SurfaceActive = Color(0xFF34322C)
    val BorderSubtle = Color(0xFF33312B)
    val BorderStrong = Color(0xFF45423A)
    val Accent = Color(0xFFD97757)
    val AccentSoft = Color(0xFF34241D)
    val AccentText = Color(0xFFF0A78E)
    val TextPrimary = Color(0xFFF2EFE9)
    val TextSecondary = Color(0xFFA8A49B)
    val TextMuted = Color(0xFF77736B)
    val Success = Color(0xFF68B88E)
    val SuccessBg = Color(0xFF1B2B23)
    val Warning = Color(0xFFE0A35C)
    val WarningBg = Color(0xFF2F2418)
    val Danger = Color(0xFFE57373)
    val DangerBg = Color(0xFF341C1C)
}

private val ClaudeDarkColorScheme = darkColorScheme(
    primary = ClaudeColors.Accent,
    onPrimary = Color(0xFF1A110D),
    primaryContainer = ClaudeColors.AccentSoft,
    onPrimaryContainer = ClaudeColors.AccentText,
    secondary = ClaudeColors.TextSecondary,
    onSecondary = ClaudeColors.Background,
    background = ClaudeColors.Background,
    onBackground = ClaudeColors.TextPrimary,
    surface = ClaudeColors.Surface,
    onSurface = ClaudeColors.TextPrimary,
    surfaceVariant = ClaudeColors.SurfaceElevated,
    onSurfaceVariant = ClaudeColors.TextSecondary,
    outline = ClaudeColors.BorderSubtle,
    outlineVariant = ClaudeColors.BorderStrong,
    error = ClaudeColors.Danger,
    onError = Color(0xFF240B0B)
)

private val ClaudeTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 23.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 21.5.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.5.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp
    )
)

@Composable
fun LityumTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ClaudeDarkColorScheme,
        typography = ClaudeTypography,
        content = content
    )
}
