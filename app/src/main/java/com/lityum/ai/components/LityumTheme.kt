package com.lityum.ai.components

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lityum.ai.data.ThemePaletteId

val LocalLityumPalette = compositionLocalOf { LityumPalettes.CLAUDE_CHARCOAL }

object ClaudeColors {
    private var active by mutableStateOf(LityumPalettes.CLAUDE_CHARCOAL)

    internal fun apply(palette: LityumPalette) {
        if (active != palette) active = palette
    }

    val IsLight: Boolean get() = active.isLight
    val Background: Color get() = active.background
    val DrawerBg: Color get() = active.drawerBg
    val SurfaceLow: Color get() = active.surfaceLow
    val Surface: Color get() = active.surface
    val SurfaceElevated: Color get() = active.surfaceElevated
    val SurfaceHigh: Color get() = active.surfaceHigh
    val SurfaceActive: Color get() = active.surfaceActive
    val CodeBg: Color get() = active.codeBg
    val BorderSubtle: Color get() = active.borderSubtle
    val BorderStrong: Color get() = active.borderStrong
    val Accent: Color get() = active.accent
    val AccentSoft: Color get() = active.accentSoft
    val AccentText: Color get() = active.accentText
    val OnAccent: Color get() = active.onAccent
    val TextPrimary: Color get() = active.textPrimary
    val TextSecondary: Color get() = active.textSecondary
    val TextMuted: Color get() = active.textMuted
    val Success: Color get() = active.success
    val SuccessBg: Color get() = active.successBg
    val Warning: Color get() = active.warning
    val WarningBg: Color get() = active.warningBg
    val Danger: Color get() = active.danger
    val DangerBg: Color get() = active.dangerBg
}

private fun colorSchemeFor(p: LityumPalette) = if (p.isLight) {
    lightColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accentText,
        secondary = p.textSecondary,
        onSecondary = p.background,
        background = p.background,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceContainerLow = p.surfaceLow,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceHigh,
        surfaceVariant = p.surfaceElevated,
        onSurfaceVariant = p.textSecondary,
        outline = p.borderSubtle,
        outlineVariant = p.borderStrong,
        error = p.danger,
        onError = Color.White
    )
} else {
    darkColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accentText,
        secondary = p.textSecondary,
        onSecondary = p.background,
        background = p.background,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceContainerLow = p.surfaceLow,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceHigh,
        surfaceVariant = p.surfaceElevated,
        onSurfaceVariant = p.textSecondary,
        outline = p.borderSubtle,
        outlineVariant = p.borderStrong,
        error = p.danger,
        onError = Color(0xFF240B0B)
    )
}

private val ClaudeTypography = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 23.5.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.5.sp, lineHeight = 21.5.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.5.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 11.5.sp, lineHeight = 15.sp)
)

@Composable
fun LityumTheme(
    paletteId: ThemePaletteId = ThemePaletteId.CLAUDE_CHARCOAL,
    content: @Composable () -> Unit
) {
    val palette = LityumPalettes.forId(paletteId)
    ClaudeColors.apply(palette)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = palette.background.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = palette.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = palette.isLight
                isAppearanceLightNavigationBars = palette.isLight
            }
        }
    }

    CompositionLocalProvider(LocalLityumPalette provides palette) {
        MaterialTheme(
            colorScheme = colorSchemeFor(palette),
            typography = ClaudeTypography,
            content = content
        )
    }
}
