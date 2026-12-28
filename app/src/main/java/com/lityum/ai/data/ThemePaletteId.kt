package com.lityum.ai.data

import kotlinx.serialization.Serializable

@Serializable
enum class ThemePaletteId(
    val label: String,
    val subtitle: String,
    val isLight: Boolean = false
) {
    CLAUDE_CHARCOAL("Claude Charcoal", "Sıcak koyu ton (varsayılan)", isLight = false),
    OLED_BLACK("OLED Black", "Saf siyah, yüksek kontrast", isLight = false),
    DEEP_SAPPHIRE("Deep Sapphire", "Derin gece mavisi yüzeyler", isLight = false),
    WARM_PAPER_LIGHT("Warm Paper", "Aydınlık sıcak kağıt teması", isLight = true)
}
