package com.neuralkey.aikeyboard.ime

import androidx.compose.ui.graphics.Color

/** The keyboard's colors in light and dark, measured from Gboard, for the keys view and the panels. */
data class KbTheme(
    val isDark: Boolean,
    val panel: Int,
    val key: Int,
    val functionKey: Int,
    /** The round ?123 / ABC key. */
    val layerKey: Int,
    /** The round enter key, and what is selected. */
    val action: Int,
    val label: Int,
    /** The text on [layerKey] and [action], which are light in both themes. */
    val onAction: Int,
    val hint: Int,
    val popup: Int,
    val popupShadow: Int,
) {
    // Compose colors for the toolbar and panels.
    val panelC get() = Color(panel)
    val chip get() = Color(key)
    val glass get() = Color(key)
    val glassText get() = Color(label)
    val glassSecondary get() = Color(hint)
    val glassMutedIcon get() = Color(hint)
    val toolbarIcon get() = if (isDark) Color.White else Color(0xFF333333)
    // The first AI Keyboard's toolbar and Improve screen.
    val toolFill get() = if (isDark) Color(key) else Color.White.copy(alpha = 0.5f)
    val toolStroke get() = (if (isDark) Color.White else Color(0xFF1B1B1E)).copy(alpha = 0.15f)
    val card get() = if (isDark) Color(key) else Color.White
    val cardStroke get() = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.1f)
    val swap get() = if (isDark) Color(key) else Color(0xFFE7ECF2)
    val actionBar get() = if (isDark) Color(0xFF0D59F2).copy(alpha = 0.4f) else Color.White
    val waitingCard get() = if (isDark) Color(0xFF0D59F2).copy(alpha = 0.4f) else Color.White
    val chipIdle get() = if (isDark) Color(0xFF141419).copy(alpha = 0.6f) else Color.Transparent
    val chipStroke get() = Color(0xFF007FFF)
    val chipWashStart get() = chipStroke.copy(alpha = if (isDark) 0.25f else 0.15f)
    val chipWashEnd get() = chipStroke.copy(alpha = if (isDark) 0.05f else 0.02f)
    val divider get() = if (isDark) Color(0xFF46464C) else Color(0xFFC7C6CF)
    val actionC get() = Color(action)
    val onActionC get() = Color(onAction)
    val emojiArea get() = if (isDark) Color(panel) else Color.White
    val emojiBar get() = if (isDark) Color(key) else Color(panel)
    val emojiTab get() = if (isDark) Color(0xFFDAE2FF) else Color(0xFF3F5A9A)
    val accentC get() = Color(0xFF0D59F2)
    val accentSoft get() = if (isDark) Color(0xFF0D59F2).copy(alpha = 0.28f) else Color(0xFF0D59F2).copy(alpha = 0.12f)
    val menu get() = if (isDark) Color(0xFF3A3A3C) else Color.White
    val scrim get() = if (isDark) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.18f)
    val shimmer get() = if (isDark) Color.White.copy(alpha = 0.2f) else Color(0xFFDDE2F9)
    val suggestionPressed get() = Color(functionKey)
    val danger get() = Color(0xFFFF3B30)
    val refill get() = Color(0xFFF64640)
    val update get() = if (isDark) Color(0xFFF59E0B) else Color(0xFFE8860C)

    companion object {
        val LIGHT = KbTheme(
            isDark = false, panel = 0xFFF1F0F7.toInt(), key = 0xFFFFFFFF.toInt(), functionKey = 0xFFDDE2F9.toInt(),
            layerKey = 0xFFC0C6DD.toInt(), action = 0xFFB2C5FF.toInt(), label = 0xFF1A1B21.toInt(), onAction = 0xFF1A1B21.toInt(),
            hint = 0xFF45464F.toInt(), popup = 0xFFFFFFFF.toInt(), popupShadow = 0x40000000,
        )
        val DARK = KbTheme(
            isDark = true, panel = 0xFF1A1B21.toInt(), key = 0xFF2F3036.toInt(), functionKey = 0xFF46464C.toInt(),
            layerKey = 0xFFA5AAC1.toInt(), action = 0xFFDAE2FF.toInt(), label = 0xFFFFFFFF.toInt(), onAction = 0xFF1A1B21.toInt(),
            hint = 0xFFC6C6D0.toInt(), popup = 0xFF2F3036.toInt(), popupShadow = 0x80000000.toInt(),
        )
    }
}
