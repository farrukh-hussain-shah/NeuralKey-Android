package com.neuralkey.aikeyboard.ime

import androidx.compose.ui.graphics.Color

/** The keyboard's colors in light and dark (iOS AppColor keyboard*), for the keys view and the panels. */
data class KbTheme(
    val isDark: Boolean,
    val panel: Int,
    val key: Int,
    val keyPressed: Int,
    val functionKey: Int,
    val label: Int,
    val secondaryLabel: Int,
    val primary: Int,
    val primaryPressed: Int,
    val popup: Int,
    val popupShadow: Int,
    val accent: Int,
) {
    // Compose colors for the panels.
    val panelC get() = Color(panel)
    val glass get() = if (isDark) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.55f)
    val glassText get() = if (isDark) Color(0xFFE6E6E6) else Color.Black
    val glassSecondary get() = if (isDark) Color(0xFF949494) else Color(0x9E3C3C43)
    val glassMutedIcon get() = if (isDark) Color(0x99EBEBF5) else Color(0x9E3C3C43)
    val toolbarIcon get() = if (isDark) Color(0xFFE6E6E6) else Color(0xFF606060)
    val divider get() = if (isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.1f)
    val accentC get() = Color(0xFF0D59F2)
    val accentSoft get() = if (isDark) Color(0xFF0D59F2).copy(alpha = 0.28f) else Color(0xFF0D59F2).copy(alpha = 0.12f)
    val replace get() = if (isDark) Color(0xFF13295C) else Color(0xFF0D59F2).copy(alpha = 0.25f)
    val menu get() = if (isDark) Color(0xFF3A3A3C) else Color.White
    val scrim get() = if (isDark) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.18f)
    val shimmer get() = if (isDark) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.6f)
    val suggestionPressed get() = if (isDark) Color.White.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.85f)
    val danger get() = Color(0xFFFF3B30)
    val refill get() = Color(0xFFF64640)
    val update get() = if (isDark) Color(0xFFF59E0B) else Color(0xFFE8860C)

    companion object {
        val LIGHT = KbTheme(
            isDark = false, panel = 0xFFE3E4E8.toInt(), key = 0xFFFDFDFE.toInt(), keyPressed = 0xFFC9C9CE.toInt(),
            functionKey = 0xFFFDFDFE.toInt(), label = 0xFF000000.toInt(), secondaryLabel = 0x99000000.toInt(),
            primary = 0xFF0088FF.toInt(), primaryPressed = 0xFF0070D6.toInt(), popup = 0xFFFCFCFC.toInt(),
            popupShadow = 0x38000000, accent = 0xFF0D59F2.toInt(),
        )
        val DARK = KbTheme(
            isDark = true, panel = 0xFF181818.toInt(), key = 0xFF3C3C3C.toInt(), keyPressed = 0xFF2A2A2A.toInt(),
            functionKey = 0xFF3C3C3C.toInt(), label = 0xFFFFFFFF.toInt(), secondaryLabel = 0x99FFFFFF.toInt(),
            primary = 0xFF0088FF.toInt(), primaryPressed = 0xFF0070D6.toInt(), popup = 0xFF575757.toInt(),
            popupShadow = 0x80000000.toInt(), accent = 0xFF0D59F2.toInt(),
        )
    }
}
