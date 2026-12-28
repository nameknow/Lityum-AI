package com.lityum.ai.components

import androidx.compose.ui.graphics.Color
import com.lityum.ai.data.ThemePaletteId

data class LityumPalette(
    val id: ThemePaletteId,
    val isLight: Boolean,
    val background: Color,
    val drawerBg: Color,
    val surfaceLow: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHigh: Color,
    val surfaceActive: Color,
    val codeBg: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val success: Color,
    val successBg: Color,
    val warning: Color,
    val warningBg: Color,
    val danger: Color,
    val dangerBg: Color
)

object LityumPalettes {
    val CLAUDE_CHARCOAL = LityumPalette(
        id = ThemePaletteId.CLAUDE_CHARCOAL,
        isLight = false,
        background = Color(0xFF191815),
        drawerBg = Color(0xFF141310),
        surfaceLow = Color(0xFF1D1C18),
        surface = Color(0xFF21201C),
        surfaceElevated = Color(0xFF2B2A25),
        surfaceHigh = Color(0xFF31302A),
        surfaceActive = Color(0xFF36342E),
        codeBg = Color(0xFF141310),
        borderSubtle = Color(0xFF33312B),
        borderStrong = Color(0xFF47443B),
        accent = Color(0xFFD97757),
        accentSoft = Color(0xFF34241D),
        accentText = Color(0xFFF0A78E),
        onAccent = Color(0xFF1A110D),
        textPrimary = Color(0xFFF2EFE9),
        textSecondary = Color(0xFFA8A49B),
        textMuted = Color(0xFF77736B),
        success = Color(0xFF68B88E),
        successBg = Color(0xFF1B2B23),
        warning = Color(0xFFE0A35C),
        warningBg = Color(0xFF2F2418),
        danger = Color(0xFFE57373),
        dangerBg = Color(0xFF341C1C)
    )

    val OLED_BLACK = LityumPalette(
        id = ThemePaletteId.OLED_BLACK,
        isLight = false,
        background = Color(0xFF000000),
        drawerBg = Color(0xFF050505),
        surfaceLow = Color(0xFF0B0B0C),
        surface = Color(0xFF121214),
        surfaceElevated = Color(0xFF1A1A1E),
        surfaceHigh = Color(0xFF222227),
        surfaceActive = Color(0xFF2A2A31),
        codeBg = Color(0xFF09090B),
        borderSubtle = Color(0xFF232328),
        borderStrong = Color(0xFF383840),
        accent = Color(0xFFE5825E),
        accentSoft = Color(0xFF291913),
        accentText = Color(0xFFF6B59C),
        onAccent = Color(0xFF160B07),
        textPrimary = Color(0xFFF5F5F7),
        textSecondary = Color(0xFFA3A3AD),
        textMuted = Color(0xFF6C6C75),
        success = Color(0xFF56C288),
        successBg = Color(0xFF0F2117),
        warning = Color(0xFFE8AE58),
        warningBg = Color(0xFF241B0E),
        danger = Color(0xFFEF6C6C),
        dangerBg = Color(0xFF291111)
    )

    val DEEP_SAPPHIRE = LityumPalette(
        id = ThemePaletteId.DEEP_SAPPHIRE,
        isLight = false,
        background = Color(0xFF0B1220),
        drawerBg = Color(0xFF080D18),
        surfaceLow = Color(0xFF0F182A),
        surface = Color(0xFF131E33),
        surfaceElevated = Color(0xFF1B2942),
        surfaceHigh = Color(0xFF223350),
        surfaceActive = Color(0xFF293D5E),
        codeBg = Color(0xFF080E1A),
        borderSubtle = Color(0xFF24344F),
        borderStrong = Color(0xFF354A6E),
        accent = Color(0xFF5CA8FF),
        accentSoft = Color(0xFF142A47),
        accentText = Color(0xFF9AC9FF),
        onAccent = Color(0xFF061529),
        textPrimary = Color(0xFFEAF1FB),
        textSecondary = Color(0xFF9BB0CC),
        textMuted = Color(0xFF647894),
        success = Color(0xFF57C99E),
        successBg = Color(0xFF102A24),
        warning = Color(0xFFEDB664),
        warningBg = Color(0xFF2B2214),
        danger = Color(0xFFF07C7C),
        dangerBg = Color(0xFF311920)
    )

    val WARM_PAPER_LIGHT = LityumPalette(
        id = ThemePaletteId.WARM_PAPER_LIGHT,
        isLight = true,
        background = Color(0xFFF8F5EE),
        drawerBg = Color(0xFFF1EDE3),
        surfaceLow = Color(0xFFF4F0E7),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFECE7DB),
        surfaceHigh = Color(0xFFE3DDD0),
        surfaceActive = Color(0xFFDBD4C5),
        codeBg = Color(0xFF1E1D1A),
        borderSubtle = Color(0xFFDDD6C8),
        borderStrong = Color(0xFFC7BFAF),
        accent = Color(0xFFC65D3B),
        accentSoft = Color(0xFFF5E3DB),
        accentText = Color(0xFF9E4224),
        onAccent = Color(0xFFFFFBF8),
        textPrimary = Color(0xFF1F1D1A),
        textSecondary = Color(0xFF5E5A52),
        textMuted = Color(0xFF8A8479),
        success = Color(0xFF2E7D55),
        successBg = Color(0xFFE2F2E9),
        warning = Color(0xFF9D641C),
        warningBg = Color(0xFFF7EBD9),
        danger = Color(0xFFB73D3D),
        dangerBg = Color(0xFFF8E3E3)
    )

    val all: List<LityumPalette> = listOf(
        CLAUDE_CHARCOAL,
        OLED_BLACK,
        DEEP_SAPPHIRE,
        WARM_PAPER_LIGHT
    )

    fun forId(id: ThemePaletteId): LityumPalette = when (id) {
        ThemePaletteId.CLAUDE_CHARCOAL -> CLAUDE_CHARCOAL
        ThemePaletteId.OLED_BLACK -> OLED_BLACK
        ThemePaletteId.DEEP_SAPPHIRE -> DEEP_SAPPHIRE
        ThemePaletteId.WARM_PAPER_LIGHT -> WARM_PAPER_LIGHT
    }
}
